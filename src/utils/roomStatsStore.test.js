import { buildRoomStats } from './roomStatsStore';

const stay = (patientId, room, arrivalDate, plannedDeparture, hotel = 'Sunrise Resort') =>
  ({ patientId, room, hotel, arrivalDate, plannedDeparture, checkedOutAt: null });
