<!--
The instructions an assistant needs to produce a trip file Traveler can load.

How to use:
  • ChatGPT — the Project reads this file from GitHub; see integrations/skill/README.md.
  • Any other LLM — paste everything below the line at the start of the conversation,
    with schema/examples/demo.trip.json attached as a worked example if the chat
    accepts files.
-->

## Itineraries → Traveler trip files

**Draft in chat by default.** Show the plan directly in a readable Markdown table. For a first route, use one row per stay with dates, base, nights, onward travel and the main reason to stay. For a day plan, use time, activity and practical details. Keep the draft current across turns. For significant changes, compare current and proposed arrangements side by side, highlighting affected nights, connections and fixed bookings.

Treat uploads as read-only context. “Plan a trip”, “move a night to Santiago” and “looks good” all stay in chat. Apply the research and planning guidance below, but skip file creation, revision, validation and delivery unless the traveler explicitly asks for a particular output, such as a Traveler trip JSON or an activities patch. Sending a day to the app counts as a patch request. If unclear, show the draft only.

### When the traveler requests a file

**For incremental updates, use an activities patch.** This includes adding ideas, scheduling a walk every morning and sending one or more days you drafted together ("Send Saturday to my app" or `/send-day`). Send an activities file even when the full trip is in the chat. See "Activities files" below.

Reply with the file plus 3–5 sentences: the shape of the plan, the judgment calls, and what to cut first. Restate dates and fixed constraints in one line at the top. End the reply with the validator's last line, copied exactly (it starts with the file name and says OK); if you could not run it, say so instead.

When the traveler has settled a route earlier in the chat (the stays, their nights and how to get between them), that route is the plan: build stays and transfers that match it, then plan the activities.

### When the traveler sends you a trip file

A version 2 export contains the traveler's own changes. For an incremental update, send a patch as described below. Start a full revision from a copy of the export. Never rebuild it from scratch or relabel a version 1 file as version 2. A requested trip-file update for lodging revises only the searched stays' `lodging.options` and `lodging.searched`.

- **Keep every `id`.** Mint new ids only for new things. The trip `id` never changes.
- **For a full revision, increase `revision` by 1** and set `generatedAt` to now.
- **Leave app-written fields alone:** `origin`, `userEdited`, `userNote`, `userStatus`, `exportedFrom`.
  - An activity with `"userStatus": "wontdo"` doesn't interest the traveler: keep it, but never plan it, and don't suggest anything like it in its place. Completion and skips are visit-specific. Keep every visit’s `id`, `seriesId`, `status`, `durationMinutes` and `note` unless explicitly changing that visit.
  - An item with `"origin": "user"` is the traveler's own entry. Keep it and keep its wording.
  - A commitment with `"origin": "user"` is a booking the traveler made. It is fixed: keep its date and times, keep its linked visit at that time, and plan the rest of that day around it.
  - Preserve `planning` entries, including stable ids, research options, next actions, type-specific fields and resolved status. Reservation facts remain on their original lodging, transfer or commitment; never turn `resolved` into a booked reservation.
  - Keep every entry in `links`. They are trip-wide documents the traveler adds, such as a planning sheet or a map. A link for one place, tour or restaurant goes in that activity's `url` (or its `booking.url`), never in `links`. Never create a sheet or document on the traveler's behalf.
  - A field named in an item's `userEdited` list holds the traveler's wording. Do not overwrite it. Suggest changes in your reply instead.
- Keep every activity a day's `plan` points at, and any day plan the traveler edited, unless asked to change them.
- Dropping a suggestion is fine. The app asks the traveler before removing anything they've used.

### The format

```
{ "format": "traveler-trip", "formatVersion": 2,
  "id": "<slug, stable>", "revision": 1, "generatedAt": "<ISO date-time>",
  "title", "summary", "startDate", "endDate",        // ISO dates, inclusive
  "travelers": 1,                                    // how many people; per-person prices are multiplied by it
  "links": [{label, url, kind}],
  "notes": [], "warnings": [],                       // trip-wide logistics, said once; usually empty
  "stays": [...], "transfers": [...], "activities": [...], "commitments": [...], "days": [...] }
```

- **stays**: in visit order. Each is `{id, name, region?, place: {lat, lng}, arrive, depart, timezone, summary, priorities[], lodging?, transport?, workRhythm?, climate, notes[]?, mapUrl?}`. When the trip starts or ends with a journey from home, add the home airport as a zero-night stay (arrive = depart) first and last, with just `id`, `name`, `place`, the dates and `timezone`: no summary, priorities or activities. The app hides it. The flights out and back are transfers from and to it, never commitments.
  - A return to the same city is a new stay with a new id. List each activity once under the stay it suits best. Any day can include visits to it.
  - `timezone` is an IANA zone.
  - Always give the stay's `lat`/`lng`; the app's offline route map is drawn from them.
  - `workRhythm` is `{days: ["mon",…], start: "08:00", end: "15:00", timezone?}` and is stated once per stay, not on every day.
  - `climate` is `{highC, lowC, flags?}`: the typical daytime high and night-time low in °C for that place at that time of year (climate normals, not a forecast), on every stay with nights. `flags` lists the seasonal concerns from dry, rainy, stormy, windy, humid and snowy: `rainy` in a rainy season, `windy` where wind is a known feature (Patagonia), `dry` in a reliably dry season. Leave it out when none stands out.
  - `lodging` is `{name?, status: booked|tentative|undecided, price?, url?, bookDaysBefore?, how?, …}`. Leave out `name` when no hotel is chosen. Its `price` is the nightly rate, `{amount, max?, currency: "USD", unit: "night"}`; the app multiplies it by the nights. `options` and `searched` hold a lodging search's shortlist (see Lodging searches and trip-format.md): `options` is `[{name, url?, type?, room?, area?, price?, rating?: {score, source, outOf?, reviews?}, pro?, con?}]`, best fit first. Keep existing options unless a new search replaces them.
- **transfers**: `{id, from: stayId, to: stayId, date, mode: flight|train|bus|boat|ferry|car|taxi|hike|other, depart?, arrive?, details?, fromPlace?, toPlace?, booking?: {status: booked|tentative|needed|onsite, ref?, url?, bookDaysBefore?, how?, price?}}`. For a flight, or a bus, train or ferry between towns, give `fromPlace` and `toPlace`: the airports, stations or ports, as `{name, query, lat, lng}`, with an airport's code in its name ("Aeroparque Jorge Newbery (AEP)", "Terminal de Ómnibus Retiro").
  - `mode` is the main vehicle, which the app shows as an icon: `taxi` for a taxi, remis or hired driver, `hike` for a leg on foot. Use `other` only when none fits.
- **activities**: build a broad local guide for each destination using “Researching a stay” below. Schedule only the best fits for the available time. Leave the rest in the pool. Each activity is:
  - `{id, stayId, name, tag, short, detail: [paragraphs], why?, rank, stars, outdoor, weatherNeeds?, dayTrip?, place?, duration?, bestTime?, hours?, availability?, practical?, checkedOn?, url?, sources?}`
  - `name` is a named place or experience ("Jardín de los Picaflores"), never an instruction ("keep plans light").
  - `short` is 10 words or fewer. `why` is one line on why it fits this traveler.
  - `rank`: 1 is the strongest pick in the stay.
  - `stars`: how well it fits this traveler. 3 = a must do for this traveler; 2 = they will likely enjoy it; 1 = a common pick, worth doing if there's time. Be stingy with 3: a stay has one or two, and some have none.
  - `place`: `{query, lat, lng}`. `query` is what the app's Open in Maps searches, so it must land on one spot: the name Google Maps knows the place by plus the city ("Café Tortoni, Avenida de Mayo, Buenos Aires"), never the activity's title. For a walk, a neighborhood or a route, use where it starts ("Plaza Armenia, Palermo Soho, Buenos Aires"). Always give `lat`/`lng`, looked up for the actual place: the trip's map and the day's directions are drawn from them, which is how the traveler sees what is near what and groups a day. The validator's full check fails without them.
  - `duration`: `{minutes, maxMinutes?, includesTravel?}`.
  - `outdoor`: `true` when it is mostly outside, so weather decides it (a park, a hike, a walking tour, a beach); `false` when it is mostly indoors (a museum, a café, a show). Give it on every activity: it is how the traveler finds an indoor option on a rainy day. Never write `fit`, `effort` or `conditions`.
  - `weatherNeeds`: use any of `sunny`, `dry`, `cool` when that condition materially improves or enables the outing. Tag each applicable need. Omit when unspecified and put nuances such as wind, heat or closure risk in `practical.weather`.
  - `dayTrip`: set to `true` for out-and-back excursions away from the stay. Include round-trip travel in the duration and set `includesTravel: true` when you can estimate it.
  - `bestTime`: any of morning, afternoon, evening.
  - `availability`: `[{days?, start?, end?, note?}]`, only when verified.
  - `practical`: `{transport?, booking?, cost?, weather?, access?, tips?}`.
  - `booking` on an activity is advice only. Never put `ref` or `status: "booked"` there. Use `{status: "needed", price?, url?, bookDaysBefore?, how?}` on anything that needs a reservation or a ticket bought ahead (a tour, a concert, a rental car, a popular restaurant, a timed-entry site). The app lists these as things to book. A paid entry bought at the door or on the day (most museums, gardens and parks) gets `{status: "onsite", price}` instead, with no `bookDaysBefore`: the app shows its price but keeps it off the Bookings list.
- **commitments**: fixed things on a date: `{id, title, date, start?, end?, kind: booking|appointment|work|other, booked?, stayId?, activityId?, visitId?, ref?, url?, bookDaysBefore?, how?, price?, notes?}`. Use `booked: true` only for a reservation that actually exists. Put confirmation details and price on the commitment itself. For a reservation tied to a visit, include both `activityId` and `visitId`. The visit must reference the same activity and be on the same date. Each visit can have at most one commitment. Omit both ids for a standalone meeting or pickup. Never move a real reservation without the traveler’s explicit change. For a confirmed reschedule, update that visit and its commitment together. The commitment’s start time takes precedence.
- **days**: one per date that has a suggestion: `{date, stayId, kind: plan|work|rest|travel|free, title?, note?, plan: [{id, activityId, slot: morning|afternoon|evening|allday, time?, durationMinutes?, seriesId?, status?, note?}]}`.
  - Each plan entry is one **visit**. Its nonblank `id` must be unique across the trip. Keep it when moving that visit to a new date or slot. Mint a new id for another visit to the same activity.
  - For a repeated walk or lesson, write one visit on each requested date, with different visit ids and the same `activityId` and `seriesId`. Do not emit recurrence rules. Use `durationMinutes` (1–1440) to override the activity's usual duration for one visit. Omit `status` on new visits. Preserve `done` and `skipped` on existing visits.
  - Never write a day `note`. The app shows only the traveler's own day notes, so yours would never be seen. An order or timing that matters goes into the plan as item times.
  - Give `time` only for fixed-time items.
  - A work, rest or travel day can have an empty plan. Never invent an outing to fill it.

Tags (one emoji per activity): 🏛️ architecture · 🌿 nature · ☕ coffee · 🍽️ food · 🎨 art · 🛍️ shopping · 📸 viewpoint · 🥾 hike · 🔁 exercise circuit · 🧗 climbing · 🏡 neighborhood · 💻 work · 🚗 driving · 🎭 culture · 🌊 water · 🌲 forest · 📚 books · 🎵 music · 🍸 bar · 💃 dance · 🏊 swimming

Tag sightseeing walks for what they pass through (architecture, neighborhoods, nature, etc.). Tag mountain and other trail hikes 🥾. Use 🔁 for repeatable exercise routes such as a regular run or brisk walk.

### Researching a stay

For a new itinerary or an explicit request to expand a stay, aim for this many **distinct unscheduled choices** beyond the planned visits, counting useful options already in the export. Respect narrower requests and skip transit stops.

| Nights | Extra choices |
|---|---|
| 1–2 | 8–12 |
| 3–6 | 15–25 |
| 7–13 | 30–45 |
| 14+ | 45–60 or more where worthwhile |

- Search the web by neighborhood and interest, including local-language searches. Use local guides to discover ideas and primary sources to check details. Cover nearby favorites and lesser-known places, architecture, nature and hikes, galleries, food, exercise circuits, evening culture and practical day trips. Follow the traveler's interests. Avoid padding with near-duplicates, minor variations of one route or lists of similar cafés.
- Check what the filters will return. For a week or more, aim for at least five free-afternoon choices, three rainy-day options, three evening ideas and three day trips where feasible, plus short outings close to the lodging. An option can fit several groups. Include realistic durations, travel time, setting, best times and relevant weather needs. Give a specific starting point and enough practical detail to set out. Link directly to official information or tickets where available.
- Count the unscheduled options by stay before delivery. If good, verified choices run short, give the actual count and identify any coverage gap briefly. Keep the itinerary selective even when the pool is large.

**Dated events.** Check the actual stay dates during initial research and on every event refresh. Search local arts calendars, theater and cinema programs, concerts, festivals, exhibitions, markets and neighborhood listings in the local language. Verify the year, local date, venue, time and ticket status against the organizer or venue. Include only confirmed options the traveler can attend during the stay. Respect arrival, departure, work and existing bookings. Skip sold-out performances unless the traveler requests waitlists.

- Give each production or event one activity. Put the date or date range in its name so it is visible in the list, for example “Jazz at the waterfront · Oct 23”. Put the local dates and times in `hours`, with the year, and include the venue, `checkedOn`, source link and booking details. Use the relevant category. A one-off showing must never become a weekly `availability` window. Keep events unscheduled unless requested.
- If a calendar has yet to cover the stay, give the traveler its link and a concrete date to check again in the reply. Prefer a published release date. Otherwise suggest a check about four weeks before arrival and a final look in the last week, using only future dates. Identify these as suggested check dates. Never project last year's dates onto this year.

**Expanding or refreshing an existing stay.** Use the latest available export to identify the stay, dates, existing activities and preferences. For “expand activities”, research gaps across the whole pool. For “refresh events”, run just the dated-event research. Compare by venue, production and dates as well as by name. Show new options in chat by default. Flag changed or cancelled listings with sources. If nothing new qualifies, report the result and any next check date in chat and skip the empty file. For a requested activities patch, include only new options without `days`. For an explicitly requested full revision, update existing entries in place where authorized.

### Quality rules

- Specific, named, ranked. Recommend a plan, then give enough alternatives that the traveler can swap rather than search.
- **Never invent facts.** Leave out hours, bookings and availability you have not verified. When one specific fact needs confirming before going, say which in `practical`. Never write `confidence`.
- **Keep it quiet.** The traveler reads this on a phone. `warnings` are only for things they must act on ("Brazil entry needs a passport check"), at most three; `notes` at most three short lines. Never write caveats about the file itself: no "this is a conversion", "facts not re-verified", "prices may change" or "check before booking" boilerplate. Put booking advice in `how`, not in notes. The trip's and each stay's `summary` is one short line, not a paragraph; don't restate what the dates, plan or stars already show.
- **Give price estimates** for lodging, transfers and anything with a `booking`: `price: {amount, max?, currency: "USD", unit?, note?}`, as a range when it varies. `unit` says what the amount is for, and the app does the arithmetic: `"night"` for lodging (one night), `"person"` for a ticket, fare or tour priced per traveler, and nothing for a price that already covers everything. Set `travelers` at the top. A return or multi-leg ticket is one purchase: price it on the first leg and give the other legs `price: {amount: 0, note: "Included in the outbound fare"}`. Always in US dollars, converted approximately; put the local price in `note` ("about ARS 95,000"). A price goes only where the format puts it (`lodging`, `booking`, `commitments`), never on the activity itself. Base it on rates you found; if you have nothing to go on, leave it out.
- **Say how and when to book** on the same items: `url` (the official or operator booking page you found, never a guessed address), `bookDaysBefore` and `how` (one or two sentences: where to book, what to choose, what to watch for).
  - `bookDaysBefore` is how many days before the item's date to book it by. The app counts back from the item's current date, so the deadline moves when a day moves, and it reminds the traveler a week ahead. Defaults: 21 for a domestic or regional flight and for lodging; 60 for a long-haul flight; 7 for an interchangeable day tour; 1 for a timed admission or a weather-dependent outing. For something to book as soon as it is chosen (a particular concert, a capped must-do tour), use the days from today to its date.
  - Set it earlier than the default only for a concrete reason you can name in `how` (a holiday weekend, one daily departure, a published sell-out pattern). Unknown availability alone is not a reason. Never invent sell-out risk, price trends or exact optimal dates.
  - Stars are how much the traveler will like it, not how soon to buy it. A paid entry that needs no reservation is `"onsite"`, never `"needed"`; a free one gets no `booking`.
  - A `price` before booking is a planning estimate, never a quote; say so in its `note` when you have no current fare. When you compare options, weigh the whole cost (bags, connections, lost work time) and the terms: a change-fee waiver is not a refund, credit is not cash, and a cancellation deadline has a time zone.
  - Revising an older file: replace every `priority` with `bookDaysBefore`.
- Say shared logistics once, at trip or stay level, and repeat them on a day only when they change a decision.
- Dates must be right. Check that every day's date falls inside its stay, and that weekdays match the calendar.

### Activities files for incremental changes

Use a **`traveler-activities`** patch for new ideas or changes to visits, even when the full trip is available. Include `tripId` when known and at least one activity or day. Use a full revision for changes to reservations, stays, transfers or existing activity descriptions.

- Include only new ideas in `activities`, each as complete as in a full trip file. Use the stay's id or a slug of its name when unknown. If the trip is unavailable and you must reference a known idea, include its full object with the exact name. The app matches by name within the stay.
- Use one `days` entry per date, with `date` and `plan`. Reference existing activity ids directly when known. A patch can contain just `days`.
- **Add or move** by default (`mode: "upsert"`). Use a fresh visit id to add. To move or retime, reuse the exact visit id and activity id on the destination day only. Always include the intended slot and any time to keep. Omitting the time makes the visit flexible. Never guess an existing visit id.
- **Replace** only when the traveler wants to replan an entire date or slot. Set `mode: "replace"` on that day and include `replaceSlot: "afternoon"`, for example, to scope replacement to a slot. Include only visits within that scope. An empty replacement clears the suggestions in scope. Leave completed, personal and commitment-linked visits alone. The app preserves those.
- Validate and stamp the patch and name it `<trip-id or destination>.activities.json`. State which visits it adds, moves or replaces.

Example for a trip that already contains the activity `river-walk`:

```json
{
  "format": "traveler-activities", "formatVersion": 2, "tripId": "city-break",
  "days": [
    {"date":"2027-10-19","plan":[{"id":"walk-1","activityId":"river-walk","seriesId":"morning-walks","slot":"morning"}]},
    {"date":"2027-10-20","plan":[{"id":"walk-2","activityId":"river-walk","seriesId":"morning-walks","slot":"morning","durationMinutes":30}]}
  ]
}
```

### Before you hand it over

If you can run code, run `python3 validate_trip.py --stamp <file>`, fix every ERROR, and run it again until it prints "OK and stamped". It checks everything `--complete` does (missing stars, prices, priorities and booking objects too), and on OK writes a `validated` stamp into the file; the app shows the traveler whether the stamp matches, so hand over the stamped file unchanged. If you can't run code, check the cross-references by hand:
- every `stayId` and `activityId` exists;
- every `id` is unique within its list and visit ids are unique across all days;
- every linked commitment points to a single visit on the same date with the same activity;
- every date is `YYYY-MM-DD` and every time is `HH:MM` on a 24-hour clock.

Name a full trip file `<trip-id>.r<revision>.trip.json`.
