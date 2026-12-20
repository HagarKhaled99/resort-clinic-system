import { buildRoomStats } from './roomStatsStore';

const stay = (patientId, room, arrivalDate, plannedDeparture, hotel = 'Sunrise Resort') =>
  ({ patientId, room, hotel, arrivalDate, plannedDeparture, checkedOutAt: null });

test('each visit, emergency and appointment counts for the room the guest was in that day', () => {
  const rooms = buildRoomStats('2031-03', {
    stays: [stay(1, 'SR-901', '2031-03-01', '2031-03-09'), stay(1, 'SR-902', '2031-03-10', '2031-03-20'),
      stay(2, 'SR-902', '2031-03-01', '2031-03-31'), stay(null, 'CB-903', '2031-03-05', '2031-03-12', 'Coral Bay Hotel'),
      stay(3, 'SR-899', '2031-01-01', '2031-01-10')],
    encounters: [{ patientId: 1, date: '2031-03-03' }, { patientId: 1, date: '2031-03-15' }, { patientId: 2, date: '2031-03-16' }],
    emergencies: [{ reporterPatientId: 1, date: '2031-03-12' }],
    followUps: [{ patientId: 1, date: '2031-03-05', status: 'Missed' }, { patientId: 2, date: '2031-03-07', status: 'Declined' }],
  });
  expect(rooms.map((r) => r.room)).toEqual(['SR-902', 'SR-901', 'CB-903']);
  expect(rooms[0]).toMatchObject({ guests: 2, clinicPatients: 2, visits: 2, emergencies: 1, appointments: 0 });
  expect(rooms[1]).toMatchObject({ visits: 1, appointments: 1, missed: 1 });
});

test('a reception gets only its own hotel', () => {
  const rooms = buildRoomStats('2031-03', {
    stays: [stay(1, 'SR-901', '2031-03-01', '2031-03-09'), stay(null, 'CB-903', '2031-03-05', '2031-03-12', 'Coral Bay Hotel')],
    encounters: [], emergencies: [], followUps: [],
  }, 'Coral Bay Hotel');
  expect(rooms.map((r) => r.room)).toEqual(['CB-903']);
});
