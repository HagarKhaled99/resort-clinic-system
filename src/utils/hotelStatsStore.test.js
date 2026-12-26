import { buildHotelStats } from './hotelStatsStore';

const stay = (room, arrivalDate, plannedDeparture, more = {}) => ({ room, hotel: 'Sunrise Resort', guestName: 'Secret Name', nationality: 'German', arrivalDate, plannedDeparture, checkedOutAt: null, ...more });

test('occupancy of the hotel only: arrivals, departures, room nights and nationalities, never names', () => {
  const stats = buildHotelStats('2031-03', [
    stay('SR-901', '2031-03-01', '2031-03-04'), stay('SR-901', '2031-03-01', '2031-03-04', { nationality: 'Italian' }),
    stay('SR-902', '2031-02-27', '2031-04-02', { checkedOutAt: '2031-03-02T10:00:00' }), // left early
    stay('SR-903', '2031-03-30', '2031-04-05'), stay('SR-904', '2031-01-01', '2031-01-05'),
    stay('CB-101', '2031-03-01', '2031-03-09', { hotel: 'Coral Bay Hotel' }),
  ], 'Sunrise Resort');
  expect(stats).toMatchObject({ guests: 4, arrivals: 3, departures: 3, roomsUsed: 3, roomNights: 6 });
  expect(stats.rooms).toEqual([
    { room: 'SR-901', hotel: 'Sunrise Resort', guests: 2, nights: 3 }, { room: 'SR-902', hotel: 'Sunrise Resort', guests: 1, nights: 1 },
    { room: 'SR-903', hotel: 'Sunrise Resort', guests: 1, nights: 2 }]);
  expect(stats.byNationality).toEqual([{ label: 'German', count: 3 }, { label: 'Italian', count: 1 }]);
  expect(stats.guestsPerDay[0]).toEqual({ date: '2031-03-01', count: 3 });
  expect(JSON.stringify(stats)).not.toMatch(/Secret/);
});
