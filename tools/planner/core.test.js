const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const C = require('./core');
const fixture = () => JSON.parse(fs.readFileSync(require('node:path').join(__dirname, '../../schema/examples/demo.trip.json')));

test('airport gaps become unbooked rows and filling them again does not duplicate them', () => {
  const t = fixture(), before = C.coverage(t).filter(x => !x.row).length;
  assert.ok(before > 0);
  assert.equal(C.addAirportJourneys(t), before);
  assert.ok(C.coverage(t).every(x => x.row));
  assert.equal(C.addAirportJourneys(t), 0);
  const arrival = C.coverage(t).find(x => x.flight.id === 'fly-out' && x.journey === 'arrival');
  assert.equal(arrival.row.date, '2027-10-18');
  assert.equal(arrival.row.status, 'research');
  assert.equal(t.transfers.find(f => f.id === 'fly-out').booking.status, 'booked');
});

test('manual transfer and research export as a commitment plus portable planning data', () => {
  const p = C.openProject(fixture());
  const key = C.add(p.trip, {type: 'transfer', title: 'Taxi from airport', date: '2027-10-18', bookBy: '2027-10-17', stayId: 'palermo', status: 'resolved', critical: true, nextAction: 'Use the stand', fields: {Pickup: 'Terminal'}, options: [{name: 'Taxi', estimate: 'Unknown'}]});
  const exported = C.exportTrip(p), row = C.rows(exported).find(r => r.key === key);
  assert.equal(row.status, 'resolved');
  assert.equal(row.bookBy, '2027-10-17');
  assert.equal(exported.commitments.find(c => key.endsWith(c.id)).booked, false);
  assert.deepEqual(row.fields, {Pickup: 'Terminal'});
  assert.equal(row.options[0].name, 'Taxi');
  assert.equal(exported.revision, p.trip.revision + 1);
  assert.equal(exported.validated, undefined);
});

test('phone booking facts combine with independent desktop research, with defaults omitted', () => {
  const p = C.openProject(fixture()); C.addAirportJourneys(p.trip);
  const baseline = C.exportTrip(p), local = C.clone(baseline), phone = C.clone(baseline);
  const target = local.planning.find(p => p.flightId);
  target.options = [{name: 'Shuttle', notes: 'Compare luggage allowance'}];
  const c = phone.commitments.find(c => 'commitment:' + c.id === target.id);
  c.booked = true; c.ref = 'DEMO-CONFIRMATION';
  for (const p of phone.planning) { if (p.status === 'research') delete p.status; if (p.critical) delete p.critical; }
  const result = C.merge(baseline, local, phone);
  assert.deepEqual(result.conflicts, []);
  assert.equal(result.trip.commitments.find(x => x.id === c.id).ref, 'DEMO-CONFIRMATION');
  assert.equal(result.trip.planning.find(x => x.id === target.id).options[0].name, 'Shuttle');
});

test('concurrent edits and delete-versus-edit require an explicit conflict choice', () => {
  const b = fixture(), l = C.clone(b), p = C.clone(b);
  l.transfers[0].depart = '20:00'; p.transfers[0].depart = '21:00';
  let r = C.merge(b, l, p);
  assert.equal(r.conflicts.length, 1); assert.equal(r.trip.transfers[0].depart, '20:00');
  r = C.merge(b, l, p, {[r.conflicts[0].path]: 'phone'});
  assert.equal(r.trip.transfers[0].depart, '21:00');
  l.transfers.shift(); r = C.merge(b, l, p);
  assert.equal(r.conflicts.length, 1);
  assert.ok(!r.trip.transfers.some(t => t.id === b.transfers[0].id));
  assert.throws(() => C.merge(b, l, {...p, id: 'wrong-trip'}), /different trip/);
});

test('only version 2 trips with unique visits and matching reservation links are accepted', () => {
  const t = fixture(), visit = t.days.flatMap(d => d.plan || [])[0], linked = t.commitments.find(c => c.visitId);
  assert.equal(C.openProject(t).formatVersion, 1);
  assert.throws(() => C.openProject({...t, formatVersion: 1}), /version 2/);
  assert.throws(() => C.openProject({...t, days: [{date: t.startDate, plan: [visit, visit]}]}), /duplicate visit/);
  assert.throws(() => C.openProject({...t, days: [{date: t.startDate, plan: [{...visit, durationMinutes: 0}]}]}), /duration/);
  for (const change of [{visitId: undefined}, {activityId: undefined}, {date: '1900-01-01'}]) {
    assert.throws(() => C.openProject({...t, commitments: [{...linked, ...change}]}), /visit link/);
  }
  assert.throws(() => C.openProject({...t, commitments: [linked, {...linked, id: 'duplicate'}]}), /duplicate visit link/);
  t.activities[0].booking = {status: 'booked'};
  assert.throws(() => C.openProject(t), /reservation/);
});

test('booking an unplanned activity gives the new visit its own identity and research', () => {
  const t = fixture(), row = C.rows(t).find(r => r.key === 'activity:tango-show');
  const key = C.edit(t, row.key, {...row, date: '2027-10-21', start: '20:00', status: 'booked', ref: 'DEMO', notes: 'Meet by the door'});
  const visit = t.days.find(d => d.date === '2027-10-21').plan.find(v => v.activityId === 'tango-show');
  assert.equal(key, 'visit:' + visit.id);
  assert.equal(visit.slot, 'evening');
  assert.equal(C.rows(t).filter(r => r.activityId === 'tango-show').length, 1);
  const booked = C.rows(t).find(r => r.key === key);
  assert.equal(booked.status, 'booked');
  assert.equal(booked.notes, 'Meet by the door');
  assert.equal(t.activities.find(a => a.id === 'tango-show').booking.status, 'needed');
  C.edit(t, key, {...booked, ref: ''});
  const records = t.commitments.filter(c => c.visitId === visit.id);
  assert.equal(records.length, 1);
  assert.equal(records[0].ref, undefined);
  C.openProject(t);
});

test('moving and unbooking one dinner leaves a second dinner on the same day untouched', () => {
  const t = fixture(), row = C.rows(t).find(r => r.activityId === 'don-julio');
  const day = t.days.find(d => d.date === row.date);
  const repeat = {id: 'lunch', activityId: row.activityId, slot: 'afternoon', time: '13:00', seriesId: 'dining', durationMinutes: 45};
  day.plan.push(C.clone(repeat));
  C.setStatus(t, 'visit:lunch', 'booked');
  const lunch = structuredClone(t.commitments.find(c => c.visitId === 'lunch'));
  assert.equal(lunch.ref, undefined);
  C.edit(t, row.key, {...row, date: '2027-10-19', start: '20:00', ref: 'DINNER'});
  assert.deepEqual(day.plan.find(v => v.id === repeat.id), repeat);
  assert.equal(t.days.find(d => d.date === '2027-10-19').plan.find(v => 'visit:' + v.id === row.key).time, '20:00');
  C.setStatus(t, row.key, 'research');
  assert.equal(C.rows(t).find(r => r.key === row.key).status, 'research');
  assert.deepEqual(t.commitments.find(c => c.visitId === 'lunch'), lunch);
  assert.equal(C.rows(t).filter(r => r.activityId === row.activityId).length, 2);
  C.openProject(t);
});

test('moving a visit merges with phone edits to its duration and another visit that day', () => {
  const b = fixture(), l = C.clone(b), p = C.clone(b);
  const row = C.rows(l).find(r => r.activityId === 'teatro-colon');
  C.edit(l, row.key, {...row, date: '2027-10-21', start: '16:30'});
  const day = p.days.find(d => d.date === row.date);
  day.plan.find(v => 'visit:' + v.id === row.key).durationMinutes = 50;
  day.plan.find(v => 'visit:' + v.id !== row.key).status = 'done';
  const {trip, conflicts} = C.merge(b, l, p);
  assert.deepEqual(conflicts, []);
  assert.equal(trip.days.find(d => d.date === row.date).plan.some(v => v.status === 'done'), true);
  const target = trip.days.find(d => d.date === '2027-10-21').plan.find(v => 'visit:' + v.id === row.key);
  assert.equal(target.time, '16:30');
  assert.equal(target.durationMinutes, 50);
  assert.equal(trip.days.flatMap(d => d.plan || []).filter(v => 'visit:' + v.id === row.key).length, 1);
  C.openProject(trip);
});

test('conflicting moves of a reservation produce one date choice for visit and booking', () => {
  const b = fixture(), l = C.clone(b), p = C.clone(b);
  const row = C.rows(l).find(r => r.activityId === 'don-julio');
  C.edit(l, row.key, {...row, date: '2027-10-19'});
  C.edit(p, row.key, {...row, date: '2027-10-20'});
  const {conflicts} = C.merge(b, l, p);
  assert.deepEqual(conflicts.map(c => c.path), ['trip/visits/' + row.key.slice(6) + '/date']);
  const {trip} = C.merge(b, l, p, {[conflicts[0].path]: 'phone'});
  assert.equal(trip.commitments.find(c => c.id === row.commitmentId).date, '2027-10-20');
  C.openProject(trip);
});

test('new reservation versus a phone move requires a choice instead of silently shifting the booking', () => {
  const b = fixture(), l = C.clone(b), p = C.clone(b);
  const row = C.rows(l).find(r => r.activityId === 'teatro-colon');
  C.setStatus(l, row.key, 'booked');
  const day = p.days.find(d => d.date === row.date);
  const [visit] = day.plan.splice(day.plan.findIndex(v => 'visit:' + v.id === row.key), 1);
  p.days.find(d => d.date === '2027-10-21').plan.push(visit);
  const {trip, conflicts} = C.merge(b, l, p);
  assert.equal(conflicts.length, 1);
  assert.equal(trip.commitments.find(c => c.visitId === visit.id).date, row.date);
  const phone = C.merge(b, l, p, {[conflicts[0].path]: 'phone'}).trip;
  assert.equal(C.rows(phone).find(r => r.key === row.key).date, '2027-10-21');
  assert.equal(phone.commitments.some(c => c.visitId === visit.id), false);
  C.openProject(phone);
});

test('editing lodging preserves its imported check-in and check-out times', () => {
  const t = fixture(), r = C.rows(t).find(r => r.key === 'lodging:palermo');
  assert.equal(r.start, '15:00'); assert.equal(r.end, '11:00');
  C.edit(t, r.key, {...r, nextAction: 'Check entry instructions'});
  assert.equal(t.stays.find(s => s.id === 'palermo').lodging.checkIn, '15:00');
  assert.equal(t.stays.find(s => s.id === 'palermo').lodging.checkOut, '11:00');
});

test('row status changes preserve reservation details and do not invent a lodging name', () => {
  const t = fixture(), original = C.clone(t.transfers[0]);
  C.setStatus(t, 'transfer:' + original.id, 'resolved');
  assert.equal(C.rows(t).find(r => r.key === 'transfer:' + original.id).status, 'resolved');
  assert.deepEqual(t.transfers[0].booking.price, original.booking.price);
  assert.equal(t.transfers[0].booking.ref, original.booking.ref);
  C.setStatus(t, 'transfer:' + original.id, 'booked');
  assert.equal(C.rows(t).find(r => r.key === 'transfer:' + original.id).status, 'booked');
  C.setStatus(t, 'transfer:' + original.id, 'research');
  assert.equal(C.rows(t).find(r => r.key === 'transfer:' + original.id).status, 'research');
  const s = t.stays.find(s => s.id === 'madryn'); delete s.lodging.name;
  const options = C.clone(s.lodging.options);
  C.setStatus(t, 'lodging:madryn', 'resolved');
  assert.equal(s.lodging.name, undefined);
  assert.deepEqual(s.lodging.options, options);
});

test('an older phone export cannot silently discard research', () => {
  const b = fixture(), p = C.clone(b); delete p.planning;
  assert.throws(() => C.merge(b, b, p), /omitted planning details/);
  assert.throws(() => C.merge({...b, revision: 2}, {...b, revision: 2}, b), /predates/);
});

test('flight edits write native airports, times, cost and confirmation and remove stale coordinates', () => {
  const p = C.openProject(fixture()), row = C.rows(p.trip).find(r => r.key === 'transfer:fly-south');
  C.edit(p.trip, row.key, {...row, status: 'booked', start: '09:10', end: '11:25', ref: 'DEMO-FLIGHT', price: {amount: 245, currency: 'USD'}, sourceNotes: 'Demo airline flight 123; one checked bag.', fields: {...row.fields, 'Departure airport': 'Different departure airport', 'Arrival airport': 'Different arrival airport'}});
  const f = C.exportTrip(p).transfers.find(t => t.id === 'fly-south');
  assert.equal(f.depart, '09:10'); assert.equal(f.arrive, '11:25');
  assert.equal(f.fromPlace.name, 'Different departure airport'); assert.equal(f.toPlace.name, 'Different arrival airport');
  assert.equal(f.fromPlace.lat, undefined); assert.equal(f.toPlace.lng, undefined);
  assert.equal(f.booking.ref, 'DEMO-FLIGHT'); assert.equal(f.booking.price.amount, 245);
  assert.equal(f.details, 'Demo airline flight 123; one checked bag.');
});

test('unchanged native places keep their coordinates while lodging and old ground bookings accept real details', () => {
  const t = fixture(), flight = t.transfers.find(f => f.id === 'fly-south'), before = C.clone(flight.fromPlace);
  const r = C.rows(t).find(r => r.key === 'transfer:fly-south'); C.edit(t, r.key, {...r});
  assert.deepEqual(flight.fromPlace, before);
  const room = C.rows(t).find(r => r.key === 'lodging:palermo');
  C.edit(t, room.key, {...room, fields: {...room.fields, Address: '123 Demo Street'}, sourceNotes: 'Entry code in confirmation.'});
  assert.equal(t.stays.find(s => s.id === 'palermo').lodging.place.query, '123 Demo Street');
  assert.equal(t.stays.find(s => s.id === 'palermo').lodging.place.address, '123 Demo Street');
  assert.equal(t.stays.find(s => s.id === 'palermo').lodging.notes, 'Entry code in confirmation.');
  const ground = C.rows(t).find(r => r.key === 'commitment:demo-airport-taxi');
  C.edit(t, ground.key, {...ground, mode: 'taxi', start: '14:30', ref: 'DEMO-TAXI', fields: {...ground.fields, Pickup: 'Arrival hall'}, sourceNotes: 'Driver meets at the exit.'});
  const c = t.commitments.find(c => c.id === 'demo-airport-taxi');
  assert.equal(c.start, '14:30'); assert.equal(c.ref, 'DEMO-TAXI');
  assert.equal(c.place.name, 'Arrival hall'); assert.equal(c.notes, 'Driver meets at the exit.');
});

test('lodging address fields prefer the address over the property name and preserve unchanged coordinates', () => {
  const t = fixture(), s = t.stays.find(s => s.id === 'palermo');
  s.lodging.place = {name: 'Demo property', address: '123 Demo Street', query: '123 Demo Street', lat: -34.5, lng: -58.4};
  const before = C.clone(s.lodging.place), r = C.rows(t).find(r => r.key === 'lodging:palermo');
  assert.equal(r.fields.Address, '123 Demo Street');
  C.edit(t, r.key, {...r}); assert.deepEqual(s.lodging.place, before);
});

test('short method notes set transfer mode without replacing existing travel details', () => {
  const t = fixture(), f = t.transfers.find(f => f.id === 'taxi-across'), details = f.details;
  C.setNote(t, 'transfer:taxi-across', 'shuttle');
  assert.equal(f.mode, 'bus'); assert.equal(f.details, details);
  const r = C.rows(t).find(r => r.key === 'transfer:taxi-across');
  assert.equal(r.shortNote, 'shuttle'); assert.equal(r.mode, 'shuttle');
  C.setNote(t, 'transfer:taxi-across', 'Ask hotel about pickup');
  assert.equal(f.mode, 'bus'); assert.equal(f.details, details);
});

test('legacy airport notes are promoted on export but do not replace newer native phone edits', () => {
  const p = C.openProject(fixture()), f = p.trip.transfers.find(f => f.id === 'fly-south');
  delete f.fromPlace;
  const meta = p.trip.planning.find(p => p.id === 'transfer:fly-south');
  meta.fields['Departure airport'] = 'Legacy departure airport';
  meta.fields['Arrival airport'] = 'Stale arrival airport';
  const out = C.exportTrip(p), saved = out.transfers.find(f => f.id === 'fly-south');
  assert.equal(saved.fromPlace.name, 'Legacy departure airport');
  assert.equal(saved.toPlace.name, f.toPlace.name);
  assert.equal(out.planning.find(p => p.id === meta.id).fields['Arrival airport'], undefined);
  assert.equal(p.trip.transfers.find(f => f.id === 'fly-south').fromPlace, undefined);
});
