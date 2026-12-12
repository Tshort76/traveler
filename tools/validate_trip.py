#!/usr/bin/env python3
"""Validate a Traveler trip file (traveler-trip v2), or an activities file (traveler-activities v2).

Usage:
    python3 validate_trip.py trip.json [more.json ...]
    python3 validate_trip.py --complete trip.json   # also require stars, prices, priorities and booking objects
    python3 validate_trip.py --stamp trip.json      # --complete, and on OK write the "validated" stamp into the file

An activities patch adds activities or updates visits by id. The app checks
references to existing stays and activities against the selected trip.

Prints OK with a one-line summary, or each problem as ERROR / WARNING.
Exits 1 when any file has an error. Errors stop the app importing the file;
warnings are shown on the import preview but do not block it.

Standard library only, so it runs anywhere an assistant can run Python. It
reads trip.schema.json from beside this script or from ../schema/, which is
the one copy of the structural rules; the cross-reference checks (ids exist,
dates line up, time zones are real) live below because JSON Schema cannot say
them.
"""
import json
import re
import sys
from datetime import date
from pathlib import Path

try:
    from zoneinfo import ZoneInfo, ZoneInfoNotFoundError
except ImportError:  # Python < 3.9: skip the time-zone check rather than fail
    ZoneInfo = None


class Raw(str):
    """A number exactly as the file writes it, so the fingerprint matches the app's, which reads the same text."""


def _canonical(v):
    """The fingerprinted form: no whitespace, keys sorted, numbers as written. The app builds the same string."""
    if isinstance(v, dict):
        return "{" + ",".join(_quote(k) + ":" + _canonical(v[k]) for k in sorted(v)) + "}"
    if isinstance(v, list):
        return "[" + ",".join(_canonical(x) for x in v) + "]"
    if isinstance(v, Raw):
        return str(v)
    if v is True:
        return "true"
    if v is False:
        return "false"
    if v is None:
        return "null"
    if isinstance(v, str):
        return _quote(v)
    return json.dumps(v)


def _quote(s):
    out = []
    for ch in s:
        if ch in '"\\':
            out.append("\\" + ch)
        elif ord(ch) < 0x20:
            out.append("\\u%04x" % ord(ch))
        else:
            out.append(ch)
    return '"' + "".join(out) + '"'


def stamp_hash(text):
    """The fingerprint of a trip file's text: everything but the stamp itself, in canonical form."""
    import hashlib
    doc = json.loads(text, parse_float=Raw, parse_int=Raw)
    doc.pop("validated", None)
    return hashlib.sha256(_canonical(doc).encode("utf-8")).hexdigest()[:16]


def dump(trip):
    return json.dumps(trip, ensure_ascii=False, indent=2) + "\n"


def load_schema():
    here = Path(__file__).resolve().parent
    for candidate in (here / "trip.schema.json", here.parent / "schema" / "trip.schema.json"):
        if candidate.exists():
            return json.loads(candidate.read_text())
    sys.exit("validate_trip.py: cannot find trip.schema.json beside the script or in ../schema/")


class Report:
    def __init__(self):
        self.errors, self.warnings = [], []

    def error(self, where, msg):
        self.errors.append(f"{where}: {msg}" if where else msg)

    def warn(self, where, msg):
        self.warnings.append(f"{where}: {msg}" if where else msg)


# --- structural check: the subset of JSON Schema that trip.schema.json uses ---

def _type_ok(value, t):
    return {
        "object": isinstance(value, dict),
        "array": isinstance(value, list),
        "string": isinstance(value, str),
        "integer": isinstance(value, int) and not isinstance(value, bool),
        "number": isinstance(value, (int, float)) and not isinstance(value, bool),
        "boolean": isinstance(value, bool),
    }[t]


def check_schema(value, schema, root, path, rep):
    if "$ref" in schema:
        name = schema["$ref"].rsplit("/", 1)[-1]
        return check_schema(value, root["$defs"][name], root, path, rep)
    if "oneOf" in schema:
        trial = [Report() for _ in schema["oneOf"]]
        for sub, r in zip(schema["oneOf"], trial):
            check_schema(value, sub, root, path, r)
        if not any(not r.errors for r in trial):
            rep.error(path, "has the wrong type")
        return
    if "const" in schema and value != schema["const"]:
        rep.error(path, f"must be {json.dumps(schema['const'])}, got {json.dumps(value)}")
        return
    if "enum" in schema and value not in schema["enum"]:
        rep.error(path, f"must be one of {', '.join(map(str, schema['enum']))}; got {json.dumps(value)}")
        return
    t = schema.get("type")
    if t and not _type_ok(value, t):
        rep.error(path, f"must be {'an' if t[0] in 'aeiou' else 'a'} {t}")
        return
    if isinstance(value, str):
        if "pattern" in schema and not re.search(schema["pattern"], value):
            rep.error(path, f"{json.dumps(value)} is not in the expected form ({_pattern_hint(schema)})")
        if len(value) < schema.get("minLength", 0):
            rep.error(path, "must not be empty")
    if isinstance(value, (int, float)) and not isinstance(value, bool):
        if "minimum" in schema and value < schema["minimum"]:
            rep.error(path, f"must be at least {schema['minimum']}")
        if "maximum" in schema and value > schema["maximum"]:
            rep.error(path, f"must be at most {schema['maximum']}")
    if isinstance(value, list):
        if len(value) < schema.get("minItems", 0):
            rep.error(path, f"needs at least {schema['minItems']} item(s)")
        if "items" in schema:
            for i, item in enumerate(value):
                check_schema(item, schema["items"], root, f"{path}[{i}]", rep)
    if isinstance(value, dict):
        for k in schema.get("required", []):
            if k not in value:
                rep.error(path, f"missing required field '{k}'")
        props = schema.get("properties", {})
        for k, v in value.items():
            if k in props:
                check_schema(v, props[k], root, f"{path}.{k}" if path else k, rep)
            elif isinstance(schema.get("additionalProperties"), dict):
                check_schema(v, schema["additionalProperties"], root, f"{path}.{k}", rep)
            elif props:
                rep.warn(f"{path}.{k}" if path else k, "unknown field (typo?) — it will be ignored")


def _prices(value, path=""):
    """Every `price` object in the trip, with its path."""
    if isinstance(value, dict):
        for k, v in value.items():
            where = f"{path}.{k}" if path else k
            if k == "price" and isinstance(v, dict):
                yield where, v
            else:
                yield from _prices(v, where)
    elif isinstance(value, list):
        for i, v in enumerate(value):
            yield from _prices(v, f"{path}[{i}]")


def _pattern_hint(schema):
    p = schema["pattern"]
    if "\\d{4}" in p:
        return "YYYY-MM-DD"
    if "[0-5]" in p:
        return "HH:MM, 24-hour"
    if "a-z0-9" in p:
        return "lower-case slug: letters, digits, '-', '_', '.'"
    return p



def _date(s):
    try:
        return date.fromisoformat(s)
    except (TypeError, ValueError):
        return None


def _minutes(hhmm):
    try:
        h, m = hhmm.split(":")
        return int(h) * 60 + int(m)
    except (AttributeError, ValueError):
        return None


def _unique_ids(items, label, rep):
    seen = set()
    for i, it in enumerate(items):
        if not isinstance(it, dict) or not isinstance(it.get("id"), str):
            continue
        if it["id"] in seen:
            rep.error(f"{label}[{i}]", f"duplicate id '{it['id']}'")
        seen.add(it["id"])
    return seen


ACTIVITIES_FORMAT = "traveler-activities"


def check_references(trip, rep, standalone=False):
    def lst(key):
        v = trip.get(key)
        return [x for x in v if isinstance(x, dict)] if isinstance(v, list) else []

    stays, transfers, acts, commits, days = (lst(k) for k in ("stays", "transfers", "activities", "commitments", "days"))
    stay_ids = _unique_ids(stays, "stays", rep)
    _unique_ids(transfers, "transfers", rep)
    act_ids = _unique_ids(acts, "activities", rep)
    _unique_ids(commits, "commitments", rep)
    _unique_ids(lst("planning"), "planning", rep)
    for i, item in enumerate(lst("planning")):
        if item.get("stayId") and item["stayId"] not in stay_ids:
            rep.error(f"planning[{i}].stayId", "unknown stay")

    if standalone and not (acts or days):
        rep.error("", "provide at least one activity or day")

    start, end = _date(trip.get("startDate")), _date(trip.get("endDate"))
    if start and end and end < start:
        rep.error("endDate", "is before startDate")

    def in_trip(d):
        return not (start and end and d) or start <= d <= end

    prev_arrive = None
    for i, s in enumerate(stays):
        where = f"stays[{i}] ({s.get('id', '?')})"
        a, d = _date(s.get("arrive")), _date(s.get("depart"))
        if a and d:
            if d < a:
                rep.error(where, "depart is before arrive")
            if not (in_trip(a) and in_trip(d)):
                rep.warn(where, "dates fall outside the trip's startDate–endDate")
            if prev_arrive and a < prev_arrive:
                rep.warn(where, "stays should be listed in visit order")
            prev_arrive = a
        tz = s.get("timezone")
        if not tz:
            rep.warn(where, "no timezone — times will be shown in the phone's zone")
        else:
            _check_tz(tz, where, rep)
        wr = s.get("workRhythm")
        if isinstance(wr, dict):
            if wr.get("timezone"):
                _check_tz(wr["timezone"], f"{where}.workRhythm", rep)
            if (_minutes(wr.get("end")) or 0) <= (_minutes(wr.get("start")) or 0):
                rep.warn(f"{where}.workRhythm", "end is not after start")
        place = s.get("place")
        if not (isinstance(place, dict) and "lat" in place and "lng" in place):
            rep.warn(where, "no place.lat/lng — this stay cannot appear on the trip map")

    for i, t in enumerate(transfers):
        for k in ("from", "to"):
            if t.get(k) and t[k] not in stay_ids:
                rep.error(f"transfers[{i}].{k}", f"unknown stay '{t[k]}'")

    for i, a in enumerate(acts):
        if not standalone and a.get("stayId") and a["stayId"] not in stay_ids:
            rep.error(f"activities[{i}] ({a.get('id', '?')}).stayId", f"unknown stay '{a['stayId']}'")
        if isinstance(a.get("booking"), dict) and "ref" in a["booking"]:
            rep.error(f"activities[{i}].booking.ref", "put the confirmation reference on a commitment linked to the visit")
        dur = a.get("duration")
        if isinstance(dur, dict) and isinstance(dur.get("maxMinutes"), int) and isinstance(dur.get("minutes"), int):
            if dur["maxMinutes"] < dur["minutes"]:
                rep.warn(f"activities[{i}].duration", "maxMinutes is below minutes")

    for where, price in _prices(trip):
        if isinstance(price.get("amount"), (int, float)) and isinstance(price.get("max"), (int, float)) and price["max"] < price["amount"]:
            rep.error(where, "max is below amount")
        if price.get("unit") == "night" and not re.search(r"\.lodging(\.options\[\d+\])?\.price$", where):
            rep.error(f"{where}.unit", '"night" is only for lodging; give this price for the whole item')

    for i, c in enumerate(commits):
        where = f"commitments[{i}] ({c.get('id', '?')})"
        if c.get("stayId") and c["stayId"] not in stay_ids:
            rep.error(f"{where}.stayId", f"unknown stay '{c['stayId']}'")
        if c.get("activityId") and c["activityId"] not in act_ids:
            rep.error(f"{where}.activityId", f"unknown activity '{c['activityId']}'")
        d = _date(c.get("date"))
        if d and not in_trip(d):
            rep.warn(where, "date is outside the trip")
        s, e = _minutes(c.get("start")), _minutes(c.get("end"))
        if s is not None and e is not None and e <= s:
            rep.warn(where, "end is not after start")

    seen_dates = set()
    visits = {}
    planned = set()
    for i, day in enumerate(days):
        where = f"days[{i}] ({day.get('date', '?')})"
        d = _date(day.get("date"))
        if d:
            if d in seen_dates:
                rep.error(where, "a second entry for the same date")
            seen_dates.add(d)
            if not in_trip(d):
                rep.warn(where, "date is outside the trip")
        if day.get("stayId") and day["stayId"] not in stay_ids:
            rep.error(f"{where}.stayId", f"unknown stay '{day['stayId']}'")
        plan = day.get("plan") if isinstance(day.get("plan"), list) else []
        scope = day.get("replaceSlot") if standalone else None
        if scope is not None and day.get("mode") != "replace":
            rep.error(f"{where}.replaceSlot", "requires replace mode")
        for j, item in enumerate(plan):
            if not isinstance(item, dict):
                continue
            path = f"{where}.plan[{j}]"
            aid, vid = item.get("activityId"), item.get("id")
            if isinstance(aid, str):
                planned.add(aid)
                if not standalone and aid not in act_ids:
                    rep.error(path, f"unknown activity '{aid}'")
            if isinstance(vid, str):
                if vid in visits:
                    rep.error(path, f"duplicate visit id '{vid}'")
                visits[vid] = (day.get("date"), aid)
            if scope is not None and scope != item.get("slot"):
                rep.error(path, "slot must match replaceSlot")

    linked = set()
    for i, c in enumerate(commits):
        vid = c.get("visitId")
        if ("activityId" in c) != ("visitId" in c):
            rep.error(f"commitments[{i}]", "activityId and visitId must appear together")
        if not isinstance(vid, str):
            continue
        where = f"commitments[{i}].visitId"
        if vid not in visits:
            rep.error(where, f"unknown visit '{vid}'")
        elif visits[vid] != (c.get("date"), c.get("activityId")):
            rep.error(where, f"visit '{vid}' has a different date or activity")
        elif vid in linked:
            rep.error(where, f"another commitment already links to '{vid}'")
        linked.add(vid)

    for s in stays:
        a, d = _date(s.get("arrive")), _date(s.get("depart"))
        if a and d and (d - a).days > 2:
            pool = [x for x in acts if x.get("stayId") == s.get("id") and x.get("id") not in planned]
            if len(pool) < 3:
                rep.warn(f"stay {s.get('id')}", f"{(d - a).days} nights but only {len(pool)} unscheduled "
                                                f"alternative(s) — give longer stays a real pool")
    return {
        "stays": len(stays), "days": len(days), "activities": len(acts),
        "planned": len(planned & act_ids), "commitments": len(commits),
    }


def _check_tz(tz, where, rep):
    if ZoneInfo is None:
        return
    try:
        ZoneInfo(tz)
    except (ZoneInfoNotFoundError, ValueError):
        rep.error(where, f"'{tz}' is not an IANA time zone (e.g. America/Argentina/Buenos_Aires)")


def validate(trip, schema=None):
    """Return (report, summary) for an already-parsed trip document."""
    rep = Report()
    if not isinstance(trip, dict):
        rep.error("", "the file must contain one JSON object (the trip)")
        return rep, None
    schema = schema or load_schema()
    standalone = trip.get("format") == ACTIVITIES_FORMAT
    check_schema(trip, schema["$defs"]["activitiesFile"] if standalone else schema, schema, "", rep)
    summary = check_references(trip, rep, standalone)
    return rep, summary


TICKETED = {"flight", "train", "bus", "boat", "ferry"}


def _names(items, limit=6):
    shown = ", ".join(items[:limit])
    return shown + (f" and {len(items) - limit} more" if len(items) > limit else "")


def _bookings(trip):
    """Every booking-guidance object, with where it sits: lodging, transfer and activity bookings, and commitments."""
    for s in trip.get("stays", []):
        if s.get("lodging"):
            yield f"stay {s.get('id')}.lodging", s["lodging"]
    for t in trip.get("transfers", []):
        if t.get("booking"):
            yield f"transfer {t.get('id')}.booking", t["booking"]
    for a in trip.get("activities", []):
        if a.get("booking"):
            yield f"activity {a.get('id')}.booking", a["booking"]
    for c in trip.get("commitments", []):
        yield f"commitment {c.get('id')}", c


def check_complete(trip, rep):
    """--complete: the planning data the app's Bookings and stars need, which an assistant tends to skip."""
    # Strict: a field the format doesn't define is silently dropped by the app (a price on the activity
    # itself instead of in its booking, a "per": "night"), so here it fails rather than warns.
    strays = [w for w in rep.warnings if "unknown field" in w]
    rep.warnings = [w for w in rep.warnings if w not in strays]
    for w in strays:
        rep.error(None, w.replace("unknown field (typo?) — it will be ignored",
                                  "not part of the format; the app drops it. Use the field trip-format.md defines"))
    for where, p in _prices(trip):
        if p.get("currency", "USD") != "USD":
            rep.error(where, f"prices are in USD, as an approximate conversion; got {p.get('currency')}. "
                             "Put the local price in its note")
    stays = trip.get("stays", [])
    if stays and (trip.get("startDate", "") < stays[0].get("arrive", "") or trip.get("endDate", "") > stays[-1].get("depart", "")):
        rep.error("stays", "the trip starts before the first stay or ends after the last: add the home airport as a "
                           "zero-night stay first and last, and the flights as transfers to and from it")
    flights = [c.get("id", "?") for c in trip.get("commitments", [])
               if c.get("origin") != "user" and not c.get("booked") and re.search(r"\bflights?\b", c.get("title", ""), re.I)]
    if flights:
        rep.error("commitments", f"a flight still to book is a transfer between stays (from the home-airport stay "
                                 f"for the way out), not a commitment: {_names(flights)}")
    acts = [a for a in trip.get("activities", []) if a.get("origin") != "user"]
    priced = {}
    for a in acts:
        if (a.get("booking") or {}).get("price"):
            priced.setdefault(a.get("name"), []).append(a.get("stayId"))
    for name, where in priced.items():
        if len(where) > 1:
            rep.warn("activities", f"'{name}' is listed in {len(where)} stays with a price; if more than one is planned, "
                                   "its price counts more than once. List it once, under the visit it suits")
    no_stars = [a.get("id", "?") for a in acts if "stars" not in a]
    if no_stars:
        rep.error("activities", f"{len(no_stars)} have no stars (1–3): {_names(no_stars)}")
    unplaced = [a.get("id", "?") for a in acts if not {"lat", "lng"} <= set(a.get("place") or {})]
    if unplaced:
        rep.error("activities", f"{len(unplaced)} have no place.lat/lng, so the trip map can't show them: {_names(unplaced)}. "
                                "Give every activity's coordinates")
    no_outdoor = [a.get("id", "?") for a in acts if not isinstance(a.get("outdoor"), bool)]
    if no_outdoor:
        rep.error("activities", f"{len(no_outdoor)} have no outdoor (true or false): {_names(no_outdoor)}")
    unsearchable = [a.get("id", "?") for a in acts
                    if not (q := ((a.get("place") or {}).get("query") or "").strip()) or q.casefold() == (a.get("name") or "").strip().casefold()]
    if unsearchable:
        rep.error("activities", f"{len(unsearchable)} have no place.query, or one that is only the activity's name, so Open in Maps "
                                f"searches the title: {_names(unsearchable)}. Give the name Google Maps knows the place by, plus the city")
    loose = [a.get("id", "?") for a in acts if (a.get("practical") or {}).get("booking") and "booking" not in a]
    if loose:
        rep.error("activities", f"booking advice only in practical.booking, with no booking object "
                                f"{{status, bookDaysBefore, price, url?, how}}: {_names(loose)}")
    for s in trip.get("stays", []):
        lod = s.get("lodging") or {}
        overnight = _date(s.get("arrive")) and _date(s.get("depart")) and _date(s["depart"]) > _date(s["arrive"])
        if overnight and lod.get("status") != "booked":
            missing = [k for k in ("price", "bookDaysBefore") if k not in lod]
            if missing:
                rep.error(f"stay {s.get('id')}.lodging", f"needs {' and '.join(missing)}")
        if overnight and "climate" not in s:
            rep.error(f"stay {s.get('id')}", "needs climate {highC, lowC, flags?}: the typical daytime high and night low there for those dates")
    for t in trip.get("transfers", []):
        b = t.get("booking")
        if b is None and t.get("mode") in TICKETED:
            rep.error(f"transfer {t.get('id')}", "a ticketed transfer needs a booking {status, bookDaysBefore, price, how}")
        elif b is not None and b.get("status") != "booked":
            missing = [k for k in _needs(b) if k not in b]
            if missing:
                rep.error(f"transfer {t.get('id')}.booking", f"needs {' and '.join(missing)}")
    old = [where for where, b in _bookings(trip) if "priority" in b]
    if old:
        rep.error(None, f"priority is replaced by bookDaysBefore (days before the date to book by): {_names(old)}")
    booked = {c["visitId"] for c in trip.get("commitments", []) if c.get("booked") and c.get("visitId")}
    visits = {}
    for d in trip.get("days", []):
        for item in d.get("plan", []):
            visits.setdefault(item.get("activityId"), set()).add(item.get("id"))
    for a in acts:
        b = a.get("booking")
        scheduled = visits.get(a.get("id"))
        if b is not None and not (scheduled and scheduled <= booked):
            missing = [k for k in _needs(b) if k not in b]
            if missing:
                rep.error(f"activity {a.get('id')}.booking", f"needs {' and '.join(missing)}")


def _needs(booking):
    """What an open booking must carry: a price, and a lead time unless it is bought at the door ("onsite")."""
    return ("price",) if booking.get("status") == "onsite" else ("price", "bookDaysBefore")


def strip_fences(text):
    """Accept JSON pasted with a ```json fence around it, as chat UIs produce."""
    m = re.search(r"```(?:json)?\s*(\{.*\})\s*```", text, re.S)
    return m.group(1) if m else text


def main(argv):
    if len(argv) < 2:
        print(__doc__)
        return 2
    stamp = "--stamp" in argv
    complete = stamp or "--complete" in argv
    schema = load_schema()
    failed = False
    for name in [a for a in argv[1:] if a not in ("--complete", "--stamp")]:
        try:
            text = strip_fences(Path(name).read_text())
            trip = json.loads(text)
        except (OSError, json.JSONDecodeError) as e:
            print(f"{name}: ERROR: cannot read as JSON — {e}")
            failed = True
            continue
        rep, s = validate(trip, schema)
        if complete and not rep.errors:
            check_complete(trip, rep)
        old = (trip.get("validated") or {}).get("hash") if not rep.errors else None
        if old and not stamp and old != stamp_hash(text):
            rep.warn("validated", "the file changed after it was stamped; run with --stamp again")
        for e in rep.errors:
            print(f"{name}: ERROR: {e}")
        for w in rep.warnings:
            print(f"{name}: WARNING: {w}")
        if rep.errors:
            failed = True
            print(f"{name}: INVALID — {len(rep.errors)} error(s); fix them and re-run")
        else:
            if stamp:
                trip.pop("validated", None)
                trip["validated"] = {"by": "validate_trip.py", "hash": stamp_hash(dump(trip))}
                Path(name).write_text(dump(trip))
            done = f"{name}: OK{' and stamped' if stamp else ''} — "
            if trip.get("format") == ACTIVITIES_FORMAT:
                print(done + f"{s['activities']} new activities" + (f" and {s['days']} day plan(s)" if s['days'] else "")
                      + f" for {trip.get('tripId') or 'a trip'}, {len(rep.warnings)} warning(s)")
            else:
                print(done + f"'{trip.get('title')}' r{trip.get('revision')}: {s['stays']} stays, "
                      f"{s['days']} days, {s['activities']} activities ({s['planned']} planned), "
                      f"{s['commitments']} commitments, {len(rep.warnings)} warning(s)")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
