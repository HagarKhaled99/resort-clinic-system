import { render, screen } from '@testing-library/react';
import RoomStats from './RoomStats';

jest.mock('../../utils/roomStatsStore', () => ({
  useRoomStats: () => [
    { room: 'SR-214', hotel: 'Sunrise Resort', guests: 3, clinicPatients: 1, visits: 2, emergencies: 0, appointments: 1, missed: 0 },
    { room: 'CB-101', hotel: 'Coral Bay Hotel', guests: 4, clinicPatients: 0, visits: 0, emergencies: 0, appointments: 0, missed: 0 },
  ],
}));
