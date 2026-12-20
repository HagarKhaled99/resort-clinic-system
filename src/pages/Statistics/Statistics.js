import React, { useState } from 'react';
import './Statistics.css';
import useClinicData from '../../utils/useClinicData';
import { getEncounters } from '../../utils/encounterStore';
import { getPatients } from '../../utils/patientStore';
import { getFollowUps } from '../../utils/followUpStore';
import { getEmergencyAlerts } from '../../utils/emergencyStorage';
import { buildMonthlyStats, currentMonth } from './statisticsUtils';

// Chart colours from the design system (they follow the Day / Night shift theme)
const COLORS = ['var(--lagoon)', 'var(--palm)', 'var(--sun)', 'var(--orchid)', 'var(--danger)', 'var(--lagoon-ink)', 'var(--ink-muted)', 'var(--sun-ink)'];
