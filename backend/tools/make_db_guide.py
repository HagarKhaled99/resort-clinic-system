"""Builds docs/GuestCare-Database-Guide.pdf with reportlab (pip install reportlab).
Run from the project folder: python backend/tools/make_db_guide.py docs/GuestCare-Database-Guide.pdf
Update the text here when the database changes (new Flyway migration)."""
import sys
from reportlab.lib import colors
from reportlab.lib.enums import TA_LEFT
from reportlab.lib.pagesizes import A4
from reportlab.lib.styles import ParagraphStyle
from reportlab.lib.units import mm
from reportlab.pdfbase import pdfmetrics
from reportlab.pdfbase.ttfonts import TTFont
from reportlab.platypus import (KeepTogether, PageBreak, Paragraph, SimpleDocTemplate, Spacer, Table, TableStyle)
from reportlab.graphics.shapes import Drawing, Line, Polygon, Rect, String, PolyLine
from reportlab.graphics import renderPDF  # noqa: F401  (Drawing is a flowable)

OUT = sys.argv[1]
FONTS = 'C:/Windows/Fonts/'
pdfmetrics.registerFont(TTFont('Body', FONTS + 'arial.ttf'))
pdfmetrics.registerFont(TTFont('Body-Bold', FONTS + 'arialbd.ttf'))
pdfmetrics.registerFont(TTFont('Body-Italic', FONTS + 'ariali.ttf'))
pdfmetrics.registerFontFamily('Body', normal='Body', bold='Body-Bold', italic='Body-Italic', boldItalic='Body-Bold')

INK = colors.HexColor('#1f2937')
MUTED = colors.HexColor('#5b6472')
ACCENT = colors.HexColor('#1d4f91')
LINE = colors.HexColor('#d5dbe3')
SOFT = colors.HexColor('#f3f6fa')

title = ParagraphStyle('title', fontName='Body-Bold', fontSize=22, leading=27, textColor=ACCENT, spaceAfter=4)
subtitle = ParagraphStyle('subtitle', fontName='Body', fontSize=11, leading=15, textColor=MUTED, spaceAfter=14)
h1 = ParagraphStyle('h1', fontName='Body-Bold', fontSize=15, leading=19, textColor=ACCENT, spaceBefore=14, spaceAfter=6,
                    keepWithNext=True)
h2 = ParagraphStyle('h2', fontName='Body-Bold', fontSize=11.5, leading=15, textColor=INK, spaceBefore=9, spaceAfter=3,
                    keepWithNext=True)
body = ParagraphStyle('body', fontName='Body', fontSize=10.5, leading=14.5, textColor=INK, spaceAfter=6, alignment=TA_LEFT)
small = ParagraphStyle('small', parent=body, fontSize=9, leading=12, textColor=MUTED)
cell = ParagraphStyle('cell', parent=body, fontSize=9.2, leading=12, spaceAfter=0)
cellb = ParagraphStyle('cellb', parent=cell, fontName='Body-Bold')
bullet = ParagraphStyle('bullet', parent=body, leftIndent=14, bulletIndent=3, spaceAfter=3)

W = A4[0] - 2 * 20 * mm  # usable width


def P(text, style=body):
    return Paragraph(text, style)


def bullets(items):
    return [Paragraph(t, bullet, bulletText='•') for t in items]


def table(rows, widths, header=True):
    data = [[P(c, cellb if (header and i == 0) else cell) for c in r] for i, r in enumerate(rows)]
    t = Table(data, colWidths=widths, repeatRows=1 if header else 0)
    style = [
        ('GRID', (0, 0), (-1, -1), 0.5, LINE),
        ('VALIGN', (0, 0), (-1, -1), 'TOP'),
        ('LEFTPADDING', (0, 0), (-1, -1), 5), ('RIGHTPADDING', (0, 0), (-1, -1), 5),
        ('TOPPADDING', (0, 0), (-1, -1), 3), ('BOTTOMPADDING', (0, 0), (-1, -1), 4),
    ]
    if header:
        style.append(('BACKGROUND', (0, 0), (-1, 0), SOFT))
    t.setStyle(TableStyle(style))
    return t


def box(text_paras, fill=colors.HexColor('#fff7e6'), border=colors.HexColor('#e0a526')):
    t = Table([[text_paras]], colWidths=[W])
    t.setStyle(TableStyle([('BACKGROUND', (0, 0), (-1, -1), fill), ('BOX', (0, 0), (-1, -1), 0.8, border),
                           ('LEFTPADDING', (0, 0), (-1, -1), 10), ('RIGHTPADDING', (0, 0), (-1, -1), 10),
                           ('TOPPADDING', (0, 0), (-1, -1), 8), ('BOTTOMPADDING', (0, 0), (-1, -1), 6)]))
    return t


# ---------------------------------------------------------------- diagram
GROUPS = {
    'people': ('People, logins and hotel stays', colors.HexColor('#dbe8f7'), colors.HexColor('#1d4f91')),
    'visits': ('Visits', colors.HexColor('#dcf1e4'), colors.HexColor('#1f7a45')),
    'plans': ('Appointments and forms', colors.HexColor('#fdf0d5'), colors.HexColor('#a86a00')),
    'pharmacy': ('Pharmacy', colors.HexColor('#ece3f8'), colors.HexColor('#6b3fa0')),
    'other': ('Emergencies and settings', colors.HexColor('#fbe0e0'), colors.HexColor('#b42318')),
}
BW, BH = 122, 34
POS = {  # lower-left corners inside the drawing
    'emergency_alerts': (8, 520, 'other'), 'users': (180, 520, 'people'), 'password_reset_requests': (352, 520, 'people'),
    'guest_stays': (8, 405, 'people'), 'patients': (180, 405, 'people'), 'intake_forms': (352, 405, 'plans'),
    'follow_ups': (8, 290, 'plans'), 'encounters': (180, 290, 'visits'), 'classifications': (352, 290, 'visits'),
    'vital_signs': (8, 175, 'visits'), 'prescriptions': (180, 175, 'visits'), 'medications': (352, 175, 'pharmacy'),
    'clinic_settings': (8, 60, 'other'), 'stock_movements': (180, 60, 'pharmacy'), 'medication_batches': (352, 60, 'pharmacy'),
}


def anchor(name, side):
    x, y, _ = POS[name]
    return {'top': (x + BW / 2, y + BH), 'bottom': (x + BW / 2, y), 'left': (x, y + BH / 2), 'right': (x + BW, y + BH / 2),
            'top-r': (x + BW - 22, y + BH), 'bottom-r': (x + BW - 22, y), 'top-l': (x + 22, y + BH),
            'bottom-l': (x + 22, y), 'right-u': (x + BW, y + BH - 8), 'right-d': (x + BW, y + 8)}[side]


def arrow_head(d, p_from, p_to, color):
    import math
    ang = math.atan2(p_to[1] - p_from[1], p_to[0] - p_from[0])
    size = 7
    left = (p_to[0] - size * math.cos(ang - 0.42), p_to[1] - size * math.sin(ang - 0.42))
    right = (p_to[0] - size * math.cos(ang + 0.42), p_to[1] - size * math.sin(ang + 0.42))
    d.add(Polygon([p_to[0], p_to[1], left[0], left[1], right[0], right[1]], fillColor=color, strokeColor=color))


def link(d, child, cside, parent, pside, label=None, dashed=False, both=False, lx=0, ly=0):
    a, b = anchor(child, cside), anchor(parent, pside)
    color = colors.HexColor('#8a94a3') if dashed else colors.HexColor('#3b4656')
    ln = Line(a[0], a[1], b[0], b[1], strokeColor=color, strokeWidth=1.1)
    if dashed:
        ln.strokeDashArray = [3, 3]
    d.add(ln)
    arrow_head(d, a, b, color)
    if both:
        arrow_head(d, b, a, color)
    if label:
        mx, my = (a[0] + b[0]) / 2 + lx, (a[1] + b[1]) / 2 + ly
        d.add(String(mx, my, label, fontName='Body', fontSize=7, fillColor=MUTED, textAnchor='middle'))


def self_loop(d, name, label):
    x, y, _ = POS[name]
    color = colors.HexColor('#3b4656')
    pts = [x + BW - 30, y, x + BW - 30, y - 12, x + BW + 8, y - 12, x + BW + 8, y + 10, x + BW, y + 10]
    d.add(PolyLine(pts, strokeColor=color, strokeWidth=1.1))
    arrow_head(d, (x + BW + 8, y + 10), (x + BW, y + 10), color)
    d.add(String(x, y - 24, label, fontName='Body', fontSize=7, fillColor=MUTED))


def diagram():
    d = Drawing(W, 600)
    # links first (boxes are drawn on top)
    link(d, 'users', 'bottom', 'patients', 'top', 'employee login', lx=30)
    link(d, 'guest_stays', 'right', 'patients', 'left', 'patient_id', ly=4)
    link(d, 'guest_stays', 'top-r', 'users', 'bottom-l', 'room login', lx=-38, ly=-14)
    link(d, 'password_reset_requests', 'left', 'users', 'right', 'user_id', ly=4)
    link(d, 'intake_forms', 'left', 'patients', 'right', 'patient_id', ly=4)
    link(d, 'follow_ups', 'top-r', 'patients', 'bottom-l', 'patient_id', lx=-24)
    link(d, 'encounters', 'top', 'patients', 'bottom', 'patient_id', lx=26)
    link(d, 'follow_ups', 'right', 'encounters', 'left', 'both ways', both=True, ly=4)
    link(d, 'encounters', 'right', 'classifications', 'left', 'case type', ly=4)
    link(d, 'vital_signs', 'top-r', 'encounters', 'bottom-l', '1 : 1', lx=-20)
    link(d, 'prescriptions', 'top', 'encounters', 'bottom', 'encounter_id', lx=30)
    link(d, 'prescriptions', 'right', 'medications', 'left', 'medicine', ly=4)
    link(d, 'medication_batches', 'top', 'medications', 'bottom', 'medication_id', lx=34)
    link(d, 'stock_movements', 'right', 'medication_batches', 'left', 'batch_id', ly=4)
    link(d, 'stock_movements', 'top', 'prescriptions', 'bottom', 'dispensed for', lx=32)
    link(d, 'emergency_alerts', 'bottom-r', 'patients', 'top-l', 'reporter (no FK)', dashed=True, lx=-95, ly=25)
    self_loop(d, 'guest_stays', 'guardian: child → parent')
    self_loop(d, 'follow_ups', 'rebooked_as: missed → new booking')
    for name, (x, y, group) in POS.items():
        _, fill, stroke = GROUPS[group]
        d.add(Rect(x, y, BW, BH, rx=6, ry=6, fillColor=fill, strokeColor=stroke, strokeWidth=1.2))
        d.add(String(x + BW / 2, y + BH / 2 - 3.5, name, fontName='Body-Bold', fontSize=9, fillColor=INK, textAnchor='middle'))
    # legend
    lx = 8
    for key in ('people', 'visits', 'plans', 'pharmacy', 'other'):
        label, fill, stroke = GROUPS[key]
        d.add(Rect(lx, 12, 10, 10, fillColor=fill, strokeColor=stroke))
        d.add(String(lx + 14, 14, label, fontName='Body', fontSize=7.5, fillColor=INK))
        lx += 14 + pdfmetrics.stringWidth(label, 'Body', 7.5) + 14
    return d


# ---------------------------------------------------------------- content
story = []
story.append(P('GuestCare – the database explained', title))
story.append(P('Resort clinic system · 99-complete-project · state of 15 December 2026 '
               '(Flyway migrations V1–V22 and V905.1, demo data V900–V906)', subtitle))

story.append(P('1. Start here: the database in plain words', h1))
story.append(box([
    P('The database has <b>15 tables</b> in four groups. Think of it as four filing cabinets:', body),
    P('<b>People and logins</b> – <i>users</i> (every login: doctor, nurses, hotel, one login per room, employees), '
      '<i>guest_stays</i> (the hotel\'s list: every person checked in, one row per person per stay), '
      '<i>patients</i> (the clinic\'s medical record – only people who used the clinic), '
      '<i>password_reset_requests</i>.', body),
    P('<b>Clinical record</b> – <i>encounters</i> (visits) with <i>vital_signs</i> and <i>prescriptions</i>, '
      '<i>classifications</i> (case types), <i>follow_ups</i> (planned visits and bookings), <i>intake_forms</i>, '
      '<i>clinic_settings</i> (hours and the doctor\'s phone).', body),
    P('<b>Pharmacy</b> – <i>medications</i> → <i>medication_batches</i> (each delivery with its expiry) → '
      '<i>stock_movements</i> (every unit in or out).', body),
    P('<b>Emergencies</b> – <i>emergency_alerts</i>: reports that go straight to the doctor.', body),
    P('<b>The most important rule:</b> the hotel writes <i>guest_stays</i>; the clinic writes <i>patients</i>. '
      'A hotel guest becomes a clinic patient only when they book, send the intake form, report an emergency or come '
      'in as a walk-in. So the doctor\'s lists hold only people who needed the clinic.', body),
], ))
story.append(Spacer(1, 6))
story.append(P('Good to know', h2))
story.extend(bullets([
    'Your data is in a file on disk (<i>guestcare-db</i> in your Windows user folder), so it stays after a restart.',
    'To start again with only the demo data: stop the backend, delete the folder <i>guestcare-db</i>, start the backend. '
    'Flyway builds the tables and the demo data again.',
]))

story.append(P('2. How the tables are built: Flyway', h1))
story.append(P('Nobody creates tables by hand. When the backend starts, <b>Flyway</b> runs the SQL files in '
               '<font face="Body-Bold">backend/src/main/resources/db/migration</font> (V1 … V22 and V905.1: the structure) and '
               '<font face="Body-Bold">db/demo</font> (V900 … V906: synthetic demo people, visits and medicines – V906 replaces all of it with one realistic set, section 8). '
               'It writes each file it has run into <font face="Body-Bold">flyway_schema_history</font> and runs only the '
               'new ones next time. Hibernate then checks that the Java classes match the tables '
               '(<font face="Body-Bold">ddl-auto=validate</font>); it never changes them.'))
story.append(P('<b>Rule:</b> never edit a migration that has already run on a shared database. Add a new file with the '
               'next number (V23, V907, …).'))

story.append(P('Where the data lives', h2))
story.append(table([
    ['Where', 'Database', 'Keeps data?'],
    ['Your computer (99 folder)', 'H2 file ~/guestcare-db/clinic', 'Yes'],
    ['Automatic tests', 'H2 in memory, without the demo data (except the demo tests)', 'No – clean every run'],
    ['Team database / a deployed backend', 'PostgreSQL (e.g. Neon) – only DB_URL, DB_USERNAME and DB_PASSWORD change', 'Yes'],
    ['Public website (Vercel)', 'None – demo mode, data in the browser only', 'Only in that browser'],
], [W * 0.3, W * 0.48, W * 0.22]))

story.append(PageBreak())
story.append(P('3. The 15 tables at a glance', h1))
story.append(P('An arrow goes from the table that holds the link (the foreign key) to the table it points to; '
               'it reads "many → one". Example: many <b>encounters</b> (visits) point to one <b>patient</b>.', small))
story.append(diagram())
story.append(P('Not drawn, to keep the picture readable: six tables also store <i>which user did something</i>, all pointing '
               'to <b>users</b>. These are encounters.doctor_id, intake_forms.entered_by and verified_by, '
               'stock_movements.user_id, password_reset_requests.resolved_by, and emergency_alerts.reported_by and '
               'last_updated_by.', small))

story.append(P('4. What is saved when (the app → the tables)', h1))
story.append(table([
    ['Somebody does this in the app', 'These rows are written'],
    ['The hotel checks in a family (main guest + others)',
     '<b>users</b>: the room login (one per room, reused for every new guest). '
     '<b>guest_stays</b>: one row <i>per person</i>, with name, birth date, nationality, phone and language. '
     'A child gets <i>guardian_stay_id</i> = the parent\'s row. <b>No patients row yet.</b>'],
    ['A guest uses the clinic for the first time (books, sends the intake form, reports an emergency, '
     'or the nurse registers a walk-in)',
     '<b>patients</b>: a new medical record made from the hotel\'s details, or the old record if the clinic already knows '
     'the person (same name and birth date). <b>guest_stays.patient_id</b> is set.'],
    ['The guest books an appointment', '<b>follow_ups</b>: source PATIENT_BOOKING, status REQUESTED, '
     'booked_slot = "date time" (unique, so a slot cannot be booked twice).'],
    ['The guest sends the intake form', '<b>intake_forms</b>: every answer as JSON, submitted_by_patient = TRUE, '
     'verified_at empty. Typed text is translated to English for the doctor; the guest\'s own words are kept.'],
    ['The nurse or doctor presses "Reviewed"', '<b>intake_forms</b>: verified_by and verified_at. '
     '<b>patients</b>: allergies, chronic_diseases and current_medicines are updated.'],
    ['The doctor saves a visit', '<b>encounters</b> + <b>vital_signs</b> (1 : 1) + <b>prescriptions</b>. For each medicine '
     'given: <b>stock_movements</b> (DISPENSED) and a smaller <b>medication_batches.quantity</b>. A follow-up planned in '
     'the visit: <b>follow_ups</b> (source ENCOUNTER).'],
    ['The pharmacy receives medicine', '<b>medication_batches</b> (batch number, quantity, expiry) + '
     '<b>stock_movements</b> (RECEIVED).'],
    ['Somebody reports an emergency', '<b>emergency_alerts</b>: status SENT, then ACKNOWLEDGED → ON_THE_WAY → COMPLETED, '
     'or DECLINED with the doctor\'s advice.'],
    ['"Forgot password?"', '<b>password_reset_requests</b>: status PENDING, then DONE.'],
    ['The hotel checks the room out (or the night job does it)', '<b>guest_stays</b>: checked_out_at and check_out_type '
     '(HOTEL, EARLY or AUTOMATIC) for every person in the room. <b>users</b>: the room login is switched off and its '
     'password cleared. <b>patients</b> rows are never deleted.'],
], [W * 0.36, W * 0.64]))

story.append(PageBreak())
story.append(P('5. Every table', h1))
TABLES = [
    ('users', 'Every login.',
     'role (DOCTOR, NURSE, PATIENT, HOTEL) · username (unique) · password_hash (never the password itself) · '
     'active · must_change_password · check_out_date (room logins) · hotel_code (SR, CB, DR for a reception) · '
     'phone_number (employee logins) · patient_id',
     'Room login: one per room (e.g. "sr-214"), shared by everybody in that room. Employee login: the username is '
     'the phone number, and patient_id points to the employee\'s record.'),
    ('patients', 'The medical record of one person. Made only when the person uses the clinic. Never deleted.',
     'full_name · date_of_birth · sex · nationality · phone · language · passport_number · no_passport_reason · '
     'patient_type (GUEST, STAFF, NON_GUEST) · allergies · chronic_diseases · current_medicines · place_of_stay · room · '
     'arrival_date · departure_date',
     'place_of_stay, room and the dates are a copy of the open hotel stay, so the clinic can search by room quickly.'),
    ('guest_stays', 'The hotel\'s list: one row per person per stay. This is where checked-out guests are kept.',
     'room · hotel · arrival_date · planned_departure · checked_in_at · checked_out_at · check_out_type · '
     'full_name · date_of_birth · sex · nationality · phone · address · language · passport_number · '
     'no_passport_reason · main_guest · guardian_stay_id · room_account_id → users · patient_id → patients',
     'patient_id is empty until the person uses the clinic, so the clinic only sees guests who need it. '
     'guardian_stay_id links a child to the parent in the same room.'),
    ('password_reset_requests', '"Forgot password?" requests.',
     'user_id → users · status (PENDING, DONE) · requested_at · resolved_by → users · resolved_at',
     'Guests and employees are handled by the hotel; doctor and nurse accounts by the doctor.'),
    ('encounters', 'One clinic visit.',
     'patient_id · doctor_id → users · classification_id · follow_up_id (the follow-up this visit completes) · '
     'visit_datetime · complaint · history · examination · diagnosis · diagnosis_status (PROVISIONAL, CONFIRMED) · '
     'treatment · instructions · notes', ''),
    ('vital_signs', 'The measurements of one visit (exactly one row per visit).',
     'encounter_id (unique) · temperature · systolic · diastolic · pulse · respiratory_rate · spo2 · weight', ''),
    ('prescriptions', 'Medicines given in a visit.',
     'encounter_id · medication_id · quantity · dose · frequency · duration_days', ''),
    ('classifications', 'Case types for the monthly statistics (7 rows, e.g. Respiratory, Injury / Trauma).',
     'name (unique) · active', ''),
    ('follow_ups', 'Planned visits and the patients\' own bookings.',
     'patient_id · encounter_id (the visit that planned it) · source (ENCOUNTER, STAFF, PATIENT_BOOKING) · '
     'appointment_date · appointment_time · reason · status (REQUESTED, UPCOMING, COMPLETED, MISSED, DECLINED) · '
     'booked_slot · rebooked_as → follow_ups · created_at',
     'A missed appointment that is booked again points to the new booking (rebooked_as).'),
    ('intake_forms', 'The 31-question intake form.',
     'patient_id · language · answers (JSON) · signed_date · submitted_by_patient · entered_by → users · '
     'verified_by → users · verified_at · created_at',
     'Each answer in the JSON: {answer: YES/NO, details (English), original (the patient\'s own words)}.'),
    ('medications', 'The medicine list.', 'name · type (TABLET, SYRUP, …) · min_quantity (low-stock warning level)', ''),
    ('medication_batches', 'Every delivery of a medicine, with its own expiry date.',
     'medication_id · batch_number (unique per medicine) · quantity · expiry_date', ''),
    ('stock_movements', 'Every unit in or out: the stock history.',
     'batch_id · type (RECEIVED, DISPENSED, ADJUSTED) · quantity · prescription_id · user_id → users · note · created_at', ''),
    ('emergency_alerts', 'Emergency reports. They go straight to the doctor.',
     'type · location · description · phone · photo · reported_by → users · reporter_name · reporter_role · '
     'reporter_patient_id · status · doctor_advice · declined_by → users · declined_at · created_at · acknowledged_at · '
     'on_the_way_at · completed_at · last_updated_by → users',
     'doctor_advice, declined_by and declined_at are filled only when the doctor answers "not an emergency" '
     '(renamed from nurse_advice / reviewed_by / reviewed_at in V905.1). reporter_patient_id is empty when somebody '
     'reports from the login page without an account.'),
    ('clinic_settings', 'One row: the clinic hours and the doctor\'s phone for the "Call the doctor" button.',
     'doctor_name · doctor_phone · morning_start · morning_end · evening_start · evening_end', ''),
]
for name, purpose, cols, note in TABLES:
    rows = [[f'<b>{name}</b>', purpose], ['Columns', cols]]
    if note:
        rows.append(['Note', note])
    t = table(rows, [W * 0.27, W * 0.73], header=False)
    t.setStyle(TableStyle([('BACKGROUND', (0, 0), (-1, 0), SOFT)]))
    story.append(KeepTogether([t, Spacer(1, 6)]))

story.append(PageBreak())
story.append(P('6. Example: a mother and her son', h1))
story.append(P('This is your test, replayed on a test backend with a database file, then read back from the file '
               'after the backend was stopped (12 December 2026). Names are made up.'))
story.append(table([
    ['Step', 'Rows in the database'],
    ['1. The hotel checks Mona Hassan (adult, main guest) and her son Omar (9) in to room DR-305',
     'guest_stays #23: Mona Hassan, main_guest = TRUE, patient_id empty<br/>'
     'guest_stays #24: Omar Hassan, main_guest = FALSE, guardian_stay_id = 23, patient_id empty<br/>'
     'users: the room login "dr-305" is switched on with the chosen password'],
    ['2. In the room portal Mona chooses Omar and books an appointment',
     'patients #22: Omar Hassan (made from the hotel\'s details; his phone is his mother\'s)<br/>'
     'guest_stays #24: patient_id = 22<br/>'
     'follow_ups: patient 22, "Ear ache since yesterday", status REQUESTED'],
    ['3. Mona fills in the intake form for Omar (in Arabic)',
     'intake_forms: patient 22, language ar, submitted_by_patient = TRUE, verified_at empty '
     '(waiting for the nurse or doctor)'],
    ['4. The backend is stopped and the file is read again', 'All rows above are still there. Mona has no patients row, '
     'because she has not used the clinic herself, so the clinic list stays short.'],
], [W * 0.38, W * 0.62]))
story.append(Spacer(1, 4))
story.append(P('Where the clinic finds it: Omar appears in <b>Patient Records</b> (filter "In the hotel"). His form is under '
               '<b>Patient Intake Form → "Filled in by patients – to review"</b> and in the <b>Intake forms</b> section of '
               'his record, with every answer. His booking is in the nurse\'s appointment requests.'))

story.append(P('7. Health check: is everything in order?', h1))
story.append(P('Checked on a fresh database built only by Flyway, and on a copy of an existing one (15 December 2026):'))
story.extend(bullets([
    'All structure migrations and demo migrations run without errors, in order – on a new database and as an update.',
    '15 tables, all links (foreign keys) valid, and the Java classes match the tables (Hibernate validation).',
    '192 backend tests and 300 frontend tests pass.',
    'Rows after a fresh start: 35 users, 22 patients, 39 hotel stays, 26 visits, 13 appointments, 9 intake forms, '
    '25 medicines in 25 batches, 56 stock movements, 4 emergency reports.',
]))
story.append(P('Names fixed on 15 December 2026', h2))
story.extend(bullets([
    '<b>emergency_alerts.doctor_advice / declined_by / declined_at</b> (were nurse_advice / reviewed_by / reviewed_at): '
    'since V19 they hold the <i>doctor\'s</i> "not an emergency" answer (V905.1).',
    'The id counters of H2 (the next number for a new row) are checked at every start, after a bug where a check-in '
    'was refused with "primary key violation".',
]))
story.append(P('Still as it is, on purpose', h2))
story.extend(bullets([
    '<b>patients.place_of_stay, room, arrival_date, departure_date</b> are a copy of the open hotel stay, so the clinic '
    'can search by room quickly; the full history is in guest_stays.',
    '<b>users.patient_id</b> is only used by employee logins since V20; a room login finds its people through guest_stays.',
    '<b>emergency_alerts.reporter_patient_id</b> has no foreign key (it may be empty for reports from the login page).',
]))

story.append(PageBreak())
story.append(P('8. The demo data (V906) – a realistic resort clinic', h1))
story.append(P('The doctor found the old demo unrealistic (four emergencies on one day). V906 removes all old demo rows '
               '(staff accounts, clinic hours and case types stay) and loads one consistent picture. Every name, phone '
               'and passport is made up; dates count from the day the database is created. It is generated by '
               '<font face="Body-Bold">backend/tools/generate_realistic_demo.py</font>, which checks the rules before writing.'))
story.append(table([
    ['What', 'In the demo'],
    ['Staff', '1 doctor (doctor), 3 nurses on shifts (nurse – morning, nurse2 – evening, nurse3 – night), the hotel '
     'system (hotel) and the three receptions (sunrise, coralbay, desertrose). Password 1234.'],
    ['Clinic hours', '09:00–11:00 and 18:00–20:00, 30-minute slots, one patient per slot. Only visits after an '
     'emergency report are outside the hours.'],
    ['Hotels and guests', '13 rooms checked in now with 28 people (families share a room login, e.g. SR-214 = Anna, '
     'Markus and Lena Müller), 10 guests who already left (7 rooms), and Anna\'s stay from last year (returning guest) '
     '– 39 stay rows.'],
    ['Patients', '22: only the guests and employees who used the clinic. Family members who did not are only in the '
     'hotel\'s stays.'],
    ['Visits', '26 in three weeks (1–4 a day): traveller\'s diarrhoea, sunburn, swimmer\'s ear, jellyfish sting, sea '
     'urchin spines, sprains, sore throats, renal colic, a guest who forgot his blood-pressure tablets, a child with '
     'gastroenteritis. Each with vital signs, prescriptions from stock and, where needed, a follow-up.'],
    ['Appointments', '13: completed check-ups, 1 missed, 5 coming (today evening and the next two days), 1 request '
     'waiting for the nurse.'],
    ['Emergencies', '4 in three weeks, none open: a night fall (head cut), chest pain sent to hospital, a child\'s nut '
     'allergy, and 1 report the doctor answered as "not an emergency".'],
    ['Pharmacy', '25 medicines a resort clinic keeps (incl. ear drops, rehydration salts, adrenaline). Stock = '
     'deliveries minus prescriptions; 1 batch expires within 2 months.'],
    ['Other', '9 intake forms (1 sent by a guest this morning, waiting to be reviewed), 1 forgotten-password request.'],
], [W * 0.22, W * 0.78]))


def footer(canvas, doc):
    canvas.saveState()
    canvas.setFont('Body', 8)
    canvas.setFillColor(MUTED)
    canvas.drawString(20 * mm, 12 * mm, 'GuestCare – database guide · synthetic data only')
    canvas.drawRightString(A4[0] - 20 * mm, 12 * mm, f'Page {doc.page}')
    canvas.restoreState()


doc = SimpleDocTemplate(OUT, pagesize=A4, leftMargin=20 * mm, rightMargin=20 * mm, topMargin=18 * mm, bottomMargin=20 * mm,
                        title='GuestCare – the database explained', author='GuestCare team')
doc.build(story, onFirstPage=footer, onLaterPages=footer)
print('written', OUT)
