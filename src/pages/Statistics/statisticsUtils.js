import { localISO } from '../../utils/dates';
import { HOTELS } from '../../utils/hotel';

// Monthly statistics (owner: Marvey). Pure functions: easy to test, same rules as the backend
// (StatisticsService: GET /api/statistics/monthly for the doctor, GET /api/hotel/statistics for the hotels –
// one calculation, so the clinic and the hotels always see the same numbers). Only used in demo mode;
// with the backend on, the pages load the report from the database (loadMonthlyStats).

