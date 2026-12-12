"""Tests for validate_trip.py. Run: cd tools && python3 -m unittest test_validate_trip"""
import json
import re
import unittest
from pathlib import Path

import validate_trip as v

ROOT = Path(__file__).resolve().parent.parent


class ExamplesAreValid(unittest.TestCase):
    def test_every_example_validates_without_errors(self):
        files = sorted((ROOT / "schema" / "examples").glob("*.json"))
        self.assertGreaterEqual(len(files), 4)
        for f in files:
            with self.subTest(f.name):
                rep, _ = v.validate(json.loads(f.read_text()))
                self.assertEqual(rep.errors, [])


class CompletenessCheck(unittest.TestCase):
    def setUp(self):
        self.trip = json.loads((ROOT / "schema" / "examples" / "iguazu-short.trip.json").read_text())

    def errors(self, trip):
        rep = v.Report()
        v.check_complete(trip, rep)
        return rep.errors

    def test_the_example_is_complete(self):
        self.assertEqual(self.errors(self.trip), [])

    def test_a_pay_at_the_door_entry_needs_a_price_but_no_lead(self):
        a = next(x for x in self.trip["activities"] if x.get("booking", {}).get("price"))
        a["booking"] = {"status": "onsite", "price": a["booking"]["price"]}
        self.assertEqual(self.errors(self.trip), [])
        a["booking"].pop("price")
        self.assertIn(f"activity {a['id']}.booking: needs price", self.errors(self.trip)[0])

    def test_missing_stars_and_loose_booking_advice_fail(self):
        a = self.trip["activities"][0]
        del a["stars"]
        a.pop("booking", None)
        a["practical"] = {"booking": "Buy ahead."}
        errs = " ".join(self.errors(self.trip))
        self.assertIn("have no stars", errs)
        self.assertIn("practical.booking", errs)

    def test_an_activity_needs_outdoor(self):
        a = self.trip["activities"][0]
        del a["outdoor"]
        self.assertIn("have no outdoor", " ".join(self.errors(self.trip)))

    def test_an_activity_needs_a_maps_query_other_than_its_name(self):
        a = self.trip["activities"][0]
        for query in (None, a["name"], f"  {a['name'].upper()} "):
            with self.subTest(query=query):
                a["place"]["query"] = query
                self.assertIn("have no place.query", " ".join(self.errors(self.trip)))

    def test_a_field_outside_the_format_and_a_non_usd_price_fail(self):
        a = self.trip["activities"][0]
        a["price"] = {"amount": 40}
        lodging = self.trip["stays"][0]["lodging"]
        lodging["price"] = {"amount": 90000, "currency": "ARS"}
        rep, _ = v.validate(self.trip)
        v.check_complete(self.trip, rep)
        errs = " ".join(rep.errors)
        self.assertIn(".price: not part of the format", errs)
        self.assertIn("prices are in USD", errs)

    def test_an_overnight_stay_without_climate_fails(self):
        del self.trip["stays"][0]["climate"]
        self.assertIn("needs climate", " ".join(self.errors(self.trip)))

    def test_an_old_priority_must_become_book_days_before(self):
        b = self.trip["transfers"][0]["booking"]
        del b["bookDaysBefore"]
        b["priority"] = 1
        errs = " ".join(self.errors(self.trip))
        self.assertIn("priority is replaced by bookDaysBefore", errs)
        self.assertIn("needs bookDaysBefore", errs)

    def test_a_same_day_stay_needs_no_climate(self):
        s = self.trip["stays"][0]
        del s["climate"]
        s["depart"] = s["arrive"]
        self.assertNotIn("needs climate", " ".join(self.errors(self.trip)))

    def test_an_activity_without_coordinates_fails(self):
        self.trip["activities"][0]["place"] = {"query": "Somewhere, Puerto Iguazú"}
        self.assertIn("have no place.lat/lng", " ".join(self.errors(self.trip)))

    def test_unbooked_lodging_needs_a_price(self):
        lodging = self.trip["stays"][0]["lodging"]
        lodging["status"] = "tentative"
        lodging.pop("price", None)
        self.assertIn("needs price", " ".join(self.errors(self.trip)))


class Stamp(unittest.TestCase):
    def test_the_demo_carries_a_current_stamp(self):
        text = (ROOT / "schema" / "examples" / "demo.trip.json").read_text()
        self.assertEqual(json.loads(text)["validated"]["hash"], v.stamp_hash(text),
                         "re-stamp it: python3 tools/validate_trip.py --stamp schema/examples/demo.trip.json")

    def test_the_stamp_ignores_layout_but_not_content(self):
        text = (ROOT / "schema" / "examples" / "iguazu-short.trip.json").read_text()
        self.assertEqual(v.stamp_hash(text), v.stamp_hash(re.sub(r"\n\s+", "\n", text)))
        self.assertNotEqual(v.stamp_hash(text), v.stamp_hash(text.replace("Iguaz", "Iguas", 1)))


class ActivitiesFile(unittest.TestCase):
    def setUp(self):
        self.text = (ROOT / "schema" / "examples" / "demo.activities.json").read_text()
        self.doc = json.loads(self.text)

    def test_the_demo_is_complete_and_stamped(self):
        rep, s = v.validate(self.doc)
        v.check_complete(self.doc, rep)
        self.assertEqual(rep.errors, [])
        self.assertEqual(s["activities"], 4)
        self.assertEqual(self.doc["validated"]["hash"], v.stamp_hash(self.text),
                         "re-stamp it: python3 tools/validate_trip.py --stamp schema/examples/demo.activities.json")

    def test_a_stay_it_cannot_see_is_fine_but_an_activity_still_needs_its_fields(self):
        del self.doc["activities"][0]["stayId"]
        self.doc["activities"][1]["stars"] = 4
        rep, _ = v.validate(self.doc)
        errors = " ".join(rep.errors)
        self.assertIn("missing required field 'stayId'", errors)
        self.assertIn("stars: must be one of 1, 2, 3", errors)
        self.assertNotIn("unknown stay", errors)

    def test_visits_can_reference_existing_activities_in_a_days_only_patch(self):
        del self.doc["activities"]
        day = self.doc["days"][0]
        del day["mode"]
        day["plan"][0]["activityId"] = "already-in-trip"
        rep, summary = v.validate(self.doc)
        self.assertEqual([], rep.errors)
        self.assertEqual(2, summary["days"])

    def test_scoped_replacement_requires_replace_mode_and_matching_slots(self):
        day = self.doc["days"][0]
        day["replaceSlot"] = day["plan"][0]["slot"]
        self.assertEqual([], v.validate(self.doc)[0].errors)
        day["mode"] = "upsert"
        self.assertIn("requires replace mode", " ".join(v.validate(self.doc)[0].errors))
        day["mode"] = "replace"
        day["plan"][0]["slot"] = "morning" if day["replaceSlot"] != "morning" else "evening"
        self.assertIn("must match replaceSlot", " ".join(v.validate(self.doc)[0].errors))

    def test_an_empty_file_fails(self):
        self.doc.update(activities=[], days=[])
        self.assertIn("at least one activity or day", " ".join(v.validate(self.doc)[0].errors))

    def test_old_activities_file_is_rejected(self):
        self.doc["formatVersion"] = 1
        self.assertIn("formatVersion", " ".join(v.validate(self.doc)[0].errors))


class Visits(unittest.TestCase):
    def setUp(self):
        self.trip = json.loads((ROOT / "schema/examples/demo.trip.json").read_text())
        self.booking = next(c for c in self.trip["commitments"] if c.get("activityId") == "don-julio")
        self.activity = next(a for a in self.trip["activities"] if a["id"] == "don-julio")
        self.visit = next(p for d in self.trip["days"] for p in d.get("plan", []) if p["id"] == self.booking["visitId"])

    def errors(self):
        return " ".join(v.validate(self.trip)[0].errors)

    def test_link_must_point_to_the_right_activity_on_the_right_day(self):
        for k, invalid in [("activityId", "avenida-alvear"), ("date", "2027-10-19")]:
            with self.subTest(k):
                before = self.booking[k]
                self.booking[k] = invalid
                self.assertIn("different date or activity", self.errors())
                self.booking[k] = before
        for k in ("visitId", "activityId"):
            before = self.booking.pop(k)
            self.assertIn("must appear together", self.errors())
            self.booking[k] = before

    def test_one_reservation_per_visit_and_commitment_time_is_authoritative(self):
        self.booking["start"] = "21:30"
        self.assertEqual("", self.errors())
        self.trip["commitments"].append(dict(self.booking, id="another-dinner"))
        self.assertIn("already links", self.errors())

    def test_only_booked_occurrence_exempt_from_booking_advice(self):
        self.activity["booking"] = {"status": "needed"}
        rep = v.Report()
        v.check_complete(self.trip, rep)
        self.assertEqual([], rep.errors)
        self.trip["days"][1]["plan"].append(dict(self.visit, id="lunch", slot="afternoon", time="13:00"))
        self.assertEqual("", self.errors())
        v.check_complete(self.trip, rep)
        self.assertIn("don-julio.booking: needs price and bookDaysBefore", " ".join(rep.errors))

    def test_booking_and_completion_do_not_live_on_the_activity(self):
        self.activity.update(booking={"status": "booked", "ref": "123"}, userStatus="done")
        errors = self.errors()
        for field in ["booking.status", "booking.ref", "userStatus"]:
            self.assertIn(field, errors)

    def test_visit_requires_nonblank_ids_and_a_valid_duration(self):
        for field, value in [("id", " "), ("seriesId", ""), ("durationMinutes", 0), ("durationMinutes", 2.5)]:
            with self.subTest(field=field):
                old = self.visit.get(field)
                self.visit[field] = value
                self.assertIn(f".{field}", self.errors())
                if old is None:
                    del self.visit[field]
                else:
                    self.visit[field] = old
        del self.visit["id"]
        self.assertIn("missing required field 'id'", self.errors())


class InvalidFilesAreRejected(unittest.TestCase):
    REASONS = {
        "old-version": "formatVersion",
        "bad-duration": "durationMinutes",
        "duplicate-visit": "duplicate visit id",
        "unknown-visit": "unknown visit",
        "negative-book-days": "bookDaysBefore",
        "wrong-format": 'must be "traveler-trip"',
        "missing-stays": "stays",
        "bad-slot": "morning",
        "bad-timezone": "IANA",
        "unknown-activity-in-plan": "nope",
        "bad-date": "startDate",
        "depart-before-arrive": "depart is before arrive",
        "duplicate-activity-id": "cherry-creek",
        "unknown-stay": "boulder",
        "bad-price": "max is below amount",
        "bad-planning": "planning[0].status",
        "price-not-object": "lodging.price: must be an object",
        "price-without-amount": "lodging.price: missing required field 'amount'",
        "night-price-off-lodging": '"night" is only for lodging',
    }

    def test_every_invalid_fixture_fails_for_its_own_reason(self):
        names = {f.name.removesuffix(".trip.json") for f in (ROOT / "schema" / "invalid").glob("*.json")}
        self.assertEqual(names - {"not-json"}, set(self.REASONS), "a new invalid fixture needs its reason here")
        with self.assertRaises(json.JSONDecodeError):
            json.loads((ROOT / "schema" / "invalid" / "not-json.trip.json").read_text())
        for name, expected in self.REASONS.items():
            with self.subTest(name):
                rep, _ = v.validate(json.loads((ROOT / "schema" / "invalid" / f"{name}.trip.json").read_text()))
                self.assertTrue(any(expected in e for e in rep.errors), rep.errors)


class Behaviour(unittest.TestCase):
    def setUp(self):
        self.trip = json.loads((ROOT / "schema" / "examples" / "minimal.trip.json").read_text())

    def test_unknown_field_is_a_warning_not_an_error(self):
        self.trip["stays"][0]["timezon"] = "America/Denver"
        rep, _ = v.validate(self.trip)
        self.assertEqual(rep.errors, [])
        self.assertTrue(any("timezon" in w for w in rep.warnings))

    def test_activity_needs_only_a_name(self):
        self.trip["activities"] = [{"id": "x", "stayId": "denver", "name": "Just a title"}]
        rep, _ = v.validate(self.trip)
        self.assertEqual(rep.errors, [])

    def test_missing_coordinates_warn(self):
        del self.trip["stays"][0]["place"]
        rep, _ = v.validate(self.trip)
        self.assertTrue(any("trip map" in w for w in rep.warnings))

    def test_fenced_paste_is_accepted(self):
        text = "Here you go:\n```json\n" + json.dumps(self.trip) + "\n```\n"
        self.assertEqual(json.loads(v.strip_fences(text))["id"], "weekend-denver")


if __name__ == "__main__":
    unittest.main()
