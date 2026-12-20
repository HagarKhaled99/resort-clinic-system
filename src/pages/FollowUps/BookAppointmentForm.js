import React, { useState } from 'react';
import { CLINIC_SLOTS, getFreeSlots, isSlotTaken, rebookMissed, requestAppointment } from '../../utils/followUpStore';
import { todayISO } from '../../data/mockData';
import './FollowUps.css';

const DAYS_AHEAD = 7;

/** "2026-12-04" + n days, in local time. */
function addDaysISO(iso, n) {
  const d = new Date(`${iso}T12:00:00`);
  d.setDate(d.getDate() + n);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

const dateOf = (iso) => new Date(`${iso}T12:00:00`);

const ENGLISH = {
  day: 'Day',
  freeTimesOn: (weekday) => `Free times on ${weekday}`,
  crossedOut: 'Crossed-out times are taken.',
  noFree: 'No free times on this day – please choose another day.',
  reason: 'Reason',
  reasonPlaceholder: 'e.g. Sunburn on the shoulders since yesterday',
  chooseTime: 'Please tap one of the free times.',
  send: 'Send request',
  nurseConfirms: 'The nurse confirms it – you’ll see it change to Upcoming.',
  again: (reason) => `Booking again: ${reason}`,
  taken: 'taken',
};

/**
 * Patient booking (owner: Ahmed). Used inside the Patient portal (Hagar's page).
 * Phone-style screen from the design: tap a day, tap a free time, write the reason, send.
 * Taken or past times are crossed out and cannot be chosen. The request starts as
 * "Requested" and the nurse confirms or declines it on the Follow-Ups page.
 *
 * Props: patientId (required), onBooked(followUp),
 *        rebook   a MISSED follow-up to book again (same reason, no reason field),
 *        text / locale   the patient's language (portal); English by default.
 */
export default function BookAppointmentForm({ patientId, onBooked, rebook = null, text, locale = 'en-GB' }) {
  const t = { ...ENGLISH, ...text };
  const weekdayShort = (iso) => dateOf(iso).toLocaleDateString(locale, { weekday: 'short' });
  const weekdayLong = (iso) => dateOf(iso).toLocaleDateString(locale, { weekday: 'long' });
  const longDate = (iso) => dateOf(iso).toLocaleDateString(locale, { weekday: 'long', day: 'numeric', month: 'long' });
  const days = Array.from({ length: DAYS_AHEAD }, (_, i) => addDaysISO(todayISO(), i));
  // Late in the evening today has no free time left: start on the first day that has one.
  const [date, setDate] = useState(() => days.find((d) => getFreeSlots(d).length > 0) || days[0]);
  const [time, setTime] = useState('');
  const [reason, setReason] = useState('');
  const [message, setMessage] = useState({ text: '', kind: '' });

  const freeSlots = getFreeSlots(date);
  // Times already over today are not shown at all; times another patient took are shown crossed out.
  const shownSlots = CLINIC_SLOTS.filter((slot) => freeSlots.includes(slot) || isSlotTaken(date, slot));

  function chooseDay(day) {
    setDate(day);
    setTime('');
    setMessage({ text: '', kind: '' });
  }

  function handleSubmit(e) {
    e.preventDefault();
    if (!time) {
      setMessage({ text: t.chooseTime, kind: 'error' });
      return;
    }
    const result = rebook ? rebookMissed(rebook.id, { date, time }) : requestAppointment({ patientId, date, time, reason });
    if (!result.ok) {
      setMessage({ text: result.message, kind: 'error' });
      return;
    }
    setTime('');
    setReason('');
    setMessage({ text: `Request sent for ${longDate(result.followUp.date)} at ${result.followUp.time}. The nurse will confirm it.`, kind: 'success' });
    if (onBooked) onBooked(result.followUp);
  }

  return (
    <form className="book" onSubmit={handleSubmit} noValidate>
      {rebook && <p className="book-again">{t.again(rebook.reason)}</p>}
      <fieldset className="book-group">
        <legend>{t.day}</legend>
        <div className="book-days">
          {days.map((day) => (
            <button key={day} type="button" className={`book-day${day === date ? ' is-chosen' : ''}`}
                    aria-pressed={day === date} aria-label={longDate(day)} onClick={() => chooseDay(day)}>
              <small>{weekdayShort(day)}</small>
              <strong>{dateOf(day).getDate()}</strong>
            </button>
          ))}
        </div>
      </fieldset>

      <fieldset className="book-group">
        <legend>{t.freeTimesOn(weekdayLong(date))}</legend>
        <div className="book-times">
          {shownSlots.map((slot) => {
            const free = freeSlots.includes(slot);
            return (
              <button key={slot} type="button" disabled={!free}
                      className={`book-time${slot === time ? ' is-chosen' : ''}${free ? '' : ' is-taken'}`}
                      aria-pressed={slot === time} aria-label={free ? slot : `${slot} (${t.taken})`}
                      onClick={() => { setTime(slot); setMessage({ text: '', kind: '' }); }}>
                {slot}
              </button>
            );
          })}
        </div>
        <p className="book-hint">{!freeSlots.length ? t.noFree : shownSlots.length > freeSlots.length ? t.crossedOut : ''}</p>
      </fieldset>

      {!rebook && (
        <label className="book-group" htmlFor="book-reason">
          <span className="book-label">{t.reason}</span>
          <textarea id="book-reason" rows={3} value={reason} onChange={(e) => setReason(e.target.value)}
                    placeholder={t.reasonPlaceholder} />
        </label>
      )}

      {message.text && <p className={`fu-message ${message.kind}`} role="status">{message.text}</p>}

      <button type="submit" className="btn btn-primary book-send">
        {time ? `${t.send} · ${weekdayShort(date)} ${time}` : t.send}
      </button>
      <p className="book-note">{t.nurseConfirms}</p>
    </form>
  );
}
