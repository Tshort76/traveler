# Traveler

An offline-first Android travel companion: turn an assistant’s travel ideas into a plan you can carry, adjust and follow on your phone. The assistant prepares files; Traveler keeps your trip usable without a connection. Maps and external booking links need their own connectivity.

## The concepts

| Concept | What it means |
| --- | --- |
| **Trip** | The whole journey: dates, destinations, travel between them and plans. |
| **Stay** | A visit to one destination, with arrival/departure dates, lodging and a pool of activities. |
| **Activity** | Something you could do. It can remain an idea until you give it a place in a day. |
| **Itinerary** | Your day-by-day plan: selected activities alongside travel, bookings and work time. |
| **Day** | One date in the itinerary, with activities arranged around bookings, travel and work. |

```mermaid
flowchart LR
    Trip --> Stay
    Stay --> Ideas[Activity ideas]
    Stay --> Itinerary
    Ideas -->|choose and schedule| Day[Day plan]
    Itinerary --> Day
```

**Ideas are flexible; bookings are commitments.** An activity can be suggested for the morning without having a fixed time. Reservations and travel give the day its constraints.

## The App

### See the journey, then zoom into a stay

<table>
<tr>
<td width="50%" valign="top">
<a href="docs/screenshots/trip.png"><img src="docs/screenshots/trip.png" width="260" alt="Demo trip with stays, dates, transport and booking counts"></a><br>
<sub><b>Trip.</b> The route at a glance: where you sleep, when you move on and what is booked.</sub>
</td>
<td width="50%" valign="top">
<a href="docs/screenshots/stay.png"><img src="docs/screenshots/stay.png" width="260" alt="Palermo itinerary grouped by day"></a><br>
<sub><b>Stay itinerary.</b> See activities alongside travel and fixed commitments. Open a day to work on its schedule.</sub>
</td>
</tr>
</table>

### Turn possibilities into a day you can follow

<table>
<tr>
<td width="50%" valign="top">
<a href="docs/screenshots/activities.png"><img src="docs/screenshots/activities.png" width="260" alt="Palermo ideas grouped by type with dates and completion marks"></a><br>
<sub><b>Activities.</b> Your pool of ideas for the stay, including things you have scheduled, completed or ruled out. Sort by recommendation, type or duration. Combine the Afternoon or Day trips filter with a type or weather need to find an outing.</sub>
</td>
<td width="50%" valign="top">
<a href="docs/screenshots/day.png"><img src="docs/screenshots/day.png" width="260" alt="Daily timeline with flexible suggestions and timed activities around work"></a><br>
<sub><b>Day.</b> Dashed blocks are flexible suggestions; timed blocks show where activities and commitments land. Fill a gap, move an activity or leave an idea for another day.</sub>
</td>
</tr>
</table>

Tap **Traveler** on the overview to return to All trips. In a stay’s itinerary, tap a date to open the day. **Typical** shows seasonal conditions. For destinations with coordinates and dates within the next 16 days, tap **Forecast** and confirm to get daily highs, lows and precipitation chances from [Open-Meteo](https://open-meteo.com/). Traveler sends rounded coordinates and caches the forecast for 12 hours. Tap the forecast to refresh.

Tap an activity in the itinerary, the activity list or the day calendar to see its details, open Maps or mark the selected visit done. Tap its date to change the day, time or duration, or to unschedule it. For a confirmed visit the same row opens the reservation. Editing a record in Traveler does not contact the venue.

Use **Schedule → Repeat during stay** to make a visit on each selected weekday from the start date through the stay. For an activity already on the calendar, use **⋮ → Add another visit**. Each visit can have its own time, duration, completion and reservation. The visit selector switches between them.

Bookings, checklists, packing and notes are reached through the trip’s **Planning** tab. Changes save automatically and can be undone. Traveler opens to your trips. Trips marked **IN PROGRESS** show the current day and a progress bar. Tap one to open today’s calendar. If today has no destination stay, you’ll see the trip overview instead.

### The night before

Tap **🌙** on a trip or stay to preview tomorrow. Before the trip, the preview starts on the first day. Use the arrows to look ahead. From the day calendar, **+ → Prepare for this day** opens that date.

- Select a timed outing. **Edit estimate** works backward from its start using travel time, check-in lead time and an adjustable buffer. Traveler recognizes explicit instructions such as “1h20 each way” and “check in 30 minutes before”. Check the estimate against the operator’s advice. The clock button opens the phone’s alarm app for the next occurrence of that time. For later dates, add a calendar event and choose an alert there.
- Check the weather, copy a confirmation, open your tickets and tick off suggested preparations. Weather-based packing uses the forecast when available and typical conditions otherwise.
- **Plan** offers conflict fixes, indoor alternatives and ideas that fit your pace. **Last chance** highlights highly rated places with no later opening day in the stay. Apply a suggestion to edit the plan, or leave it alone.
- **Nearby** compares saved places with a chosen starting point or, on request, your approximate location. **Route** estimates travel times from straight-line distances, without traffic or street routing. Preview a shorter order for flexible stops before applying it. Directions open in Maps.

### Booking and costs

In **Planning**, tap the countdown for outstanding bookings or **Budget** for estimates, commitments and recorded payments by currency. Expand lodging with researched options and choose **Compare stays**. You can save favorites, add fees and cancellation terms, and compare nightly rates or totals. Prices and policies come from the trip and your entries. Confirm current terms with the provider.

Open **👛** from Planning or **Wallet** in a day preview. Attach an image, QR screenshot or unlocked PDF up to 24 MB with **+**. Traveler keeps an offline copy. Confirmations are still part of the trip file. Attachments, payments, favorites, researched terms and preparation settings are excluded from Traveler exports and backups. Permanent trip deletion removes these local extras. When recording a booking, the selected cancellation details can be saved with its notes.

*Screenshots use the demo trip. Explore it through Settings → Load the demo trip.*

## Trip files

Traveler uses version 2 for trips and activity patches. This release starts with a fresh local database. It leaves version 1 data in place but does not open previous trips, templates or backups. Use a version 2 file to start a trip.

## ChatGPT — the Traveler Project

[Set up a Project named **Traveler**](integrations/skill/README.md) once. Use a trip-level chat for the overall journey and separate `/plan-stay` chats to explore individual stays. The commands below are messages to send in those chats.

```mermaid
flowchart LR
    Chat[Traveler Project chat] -->|JSON file| App[Preview and import in app]
    App -->|latest trip export| Chat
    Chat -->|stay context| Guide[Plan-stay chat]
    Guide -->|activities or day patch| App
```

### Draft an itinerary

Ask “Plan my Argentina trip for [dates]” to see a table in chat. Try “Move two nights from Mendoza to Salta” to compare the current and proposed routes. Attached exports provide context. The assistant creates or updates a file only when you request that output.

### Create a trip file

**Input:** destinations, dates, preferences and fixed commitments.

> Plan my Argentina trip for [dates]. Return an itinerary JSON for Traveler.

**Output:** a validated `<trip-id>.r1.trip.json` download and a short summary. Open it with Traveler and import it. If downloading is awkward, ask “paste” and use **Paste trip JSON** in the app.

### Explore a single stay

**Input:** the latest trip export, attached to the chat or available as a Project file. Link any separate stay itinerary you want considered as supporting context; the command starts from the trip JSON.

```text
/plan-stay --trip argentina --stay Santiago
```

**Output:** a stay brief drawn from the trip, followed by a focused research conversation. Ask about options, practicalities or a particular day; existing plans and work hours provide context. No file is produced until you request one.

### Add activity ideas to a stay

**Input:** the stay name and the ideas selected in your conversation. The full trip file is optional.

> Send these Santiago activities to Traveler as an activities file, without scheduling them.

**Output:** a `traveler-activities` JSON file. Import it to add ideas to the stay’s activity pool without replacing day plans.

### Plan a day and send it to the app

**Input:** the date, stay and what you want to do. Explore options in a `/plan-stay` chat, agree on a day plan, then ask to send it to the app.

```text
/send-day YYYY-MM-DD
```

Or ask: “Send the Santiago plan we just drafted for [date] to my app.”

**Output:** a **Daily Activity Patch** file, `<trip-id>.<date>.activities.json`, containing the activities and dated plan—not a whole-trip revision. Open it with Traveler or use **Day → + → Import day plan…** and review the dates in the preview. You can request several days together. By default the patch adds new visits or updates matching visit IDs. Ask explicitly to replace a day or one time slot to clear its other suggestions. Completed visits, personal activities and visits with a commitment are protected.

### Revise the whole trip

**Input:** a fresh export from the app’s trip overview share button, plus your change request.

> Revise this trip to [change]. Keep my edits and return an updated trip JSON.

**Output:** a new `.trip.json` revision. Import it and resolve any conflicts. Use the latest phone export so the chat starts with your current plan.

### Expand a stay or check new events

Attach the latest Traveler export to your trip assistant and ask for either update.

> Expand activities for Puerto Madryn.

> Refresh events for Puerto Madryn.

The first fills gaps in the stay’s unscheduled options. For a week-long stay the planning target is 30–45 choices beyond the itinerary. The second checks local calendars for your dates and flags changes to listings you already have. Review the table in chat, then ask “Make an activities patch for these new ideas” to import them without changing day plans.

Run the event refresh when venues release their programs, or about four weeks before arrival and again in the last week. Each check runs when you ask. If nothing new turns up, the assistant replies in chat.

### Research lodging

**Input:** the latest trip export, the stay to research and any lodging preferences.

> Compare lodging for Santiago.

**Output:** a ranked table in chat. To compare the options in **Planning**, ask “Add this shortlist to the Santiago stay and return the updated trip JSON.”

## Additional Documentation

- [Key data models — UML diagrams](docs/DATA-MODELS.md)
- [Trip file format](docs/trip-format.md) · [JSON Schema](schema/trip.schema.json) · [Example files](schema/examples/)
- [Assistant instructions](prompts/itinerary-instructions.md) · [ChatGPT setup](integrations/skill/README.md)
- [Desktop planner](docs/PLANNER-SITE.md) · [Google My Maps](docs/MAPS.md)
- [Architecture](docs/ARCHITECTURE.md) · [Build, test and install](docs/BUILD.md)
- [License — MIT](LICENSE)
