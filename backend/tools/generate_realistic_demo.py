"""Generates backend/src/main/resources/db/demo/V906__realistic_demo_data.sql (owner: Hagar, Dec 2026).

Why: the doctor found the old demo data (V900–V905, patched several times) unrealistic – e.g. four emergencies on
one day. This script REPLACES all demo data with one consistent, realistic picture of a Red Sea resort clinic:

  * one doctor, three nurses, clinic hours 09:00–11:00 and 18:00–20:00 (30-minute slots, one patient per slot);
  * three hotels, 13 rooms checked in now (families share a room login), guests who already left;
  * about 1–2 clinic visits a day over three weeks – the usual resort problems (traveller's diarrhoea, sunburn,
    swimmer's ear, jellyfish and sea-urchin injuries, sprains, sore throats, a guest who forgot his tablets);
  * 4 emergency reports in three weeks, none open now, plus 1 "not an emergency" answered by the doctor;
  * only guests who USED the clinic are clinic patients – their family members exist only in the hotel's stays;
  * stock that matches every prescription (received – dispensed = what is left).

Every person, phone number, passport and story is MADE UP. Dates are relative to the day the database is created.
Works on PostgreSQL (Neon) and H2 (PostgreSQL mode). Run from the backend folder:
    python tools/generate_realistic_demo.py
The script checks the rules (clinic hours, one patient per slot, stock never below zero) before writing.
"""
import json
import os
import sys
from collections import Counter, defaultdict

OUT = sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(__file__), '..', 'src', 'main', 'resources',
                                                          'db', 'demo', 'V906__realistic_demo_data.sql')
HASH_1234 = '$2a$10$0smkXhpMtYReG3TrBI/FNe.VDZSQat4B6NEiW5hJiFHxRMNsMtQHu'
SLOTS = ['09:00', '09:30', '10:00', '10:30', '18:00', '18:30', '19:00', '19:30']
HOTELS = {'SR': 'Sunrise Resort', 'CB': 'Coral Bay Hotel', 'DR': 'Desert Rose Hotel'}

out = []
w = out.append


class Raw:
    def __init__(self, sql):
        self.sql = sql


def q(v):
    if v is None:
        return 'NULL'
    if isinstance(v, bool):
        return 'TRUE' if v else 'FALSE'
    if isinstance(v, (int, float)):
        return str(v)
    if isinstance(v, Raw):
        return v.sql
    return "'" + str(v).replace("'", "''") + "'"


def D(n):
    return Raw('CURRENT_DATE' if n == 0 else f'CURRENT_DATE {"+" if n > 0 else "-"} {abs(n)}')


def TS(n, hhmm):
    h, m = map(int, hhmm.split(':'))
    return Raw(f"CAST({D(n).sql} AS TIMESTAMP) + INTERVAL '{h * 60 + m}' MINUTE")


def SLOT(n, hhmm):
    return Raw(f"CAST({D(n).sql} AS VARCHAR) || 'T{hhmm}'")


def sel(table, col, value, key='id'):
    return Raw(f"(SELECT {key} FROM {table} WHERE {col} = {q(value)})")


def pid(name):
    return sel('patients', 'full_name', name)


def uid(username):
    return sel('users', 'username', username)


def mid(name):
    return sel('medications', 'name', name)


def bid(batch):
    return sel('medication_batches', 'batch_number', batch)


def insert(table, rows):
    cols = list(rows[0].keys())
    w(f"INSERT INTO {table} ({', '.join(cols)}) VALUES")
    w(',\n'.join('    (' + ', '.join(q(r[c]) for c in cols) + ')' for r in rows) + ';\n')


# =====================================================================================================================
# People. Each room: the guests the HOTEL checked in. 'clinic': True = this person used the clinic (patient record).
# =====================================================================================================================
def person(name, dob, sex, nat, lang, passport, phone=None, clinic=False, allergies=None, chronic=None, meds='None',
           child=False):
    return dict(name=name, dob=dob, sex=sex, nat=nat, lang=lang, passport=passport, phone=phone, clinic=clinic,
                allergies=allergies, chronic=chronic, meds=meds, child=child)


# room, arrival (days from today), departure, address, people (first = main guest), checked out (None = still here)
ROOMS = [
    ('SR-214', -4, 6, 'Leopoldstraße 41, 80802 München, Germany', [
        person('Anna Müller', '1992-03-14', 'FEMALE', 'German', 'de', 'C01X00T47', '+49 15122334455', clinic=True,
               allergies='Penicillin (rash)'),
        person('Markus Müller', '1989-06-02', 'MALE', 'German', 'de', 'C01X00T52', '+49 15198765432'),
        person('Lena Müller', '2020-04-18', 'FEMALE', 'German', 'de', 'C01X00T66', clinic=True, child=True)], None),
    ('CB-108', -3, 4, 'Tverskaya ul. 7, kv. 12, Moscow, Russia', [
        person('Ivan Petrov', '1974-07-02', 'MALE', 'Russian', 'ru', '752184396', '+7 9123456677', clinic=True,
               chronic='High blood pressure', meds='Amlodipine 5 mg once a day (forgot the pack at home)'),
        person('Elena Petrova', '1978-02-11', 'FEMALE', 'Russian', 'ru', '752184411', '+7 9123456688')], None),
    ('SR-305', -8, 5, 'Schillerstraße 3, 60313 Frankfurt, Germany', [
        person('Hans Becker', '1948-01-17', 'MALE', 'German', 'de', 'C4HB71205', '+49 1701234567', clinic=True,
               chronic='Diabetes type 2, high blood pressure', meds='Metformin 1000 mg twice a day, ramipril 5 mg'),
        person('Gisela Becker', '1951-09-30', 'FEMALE', 'German', 'de', 'C4HB71219', '+49 1701234568')], None),
    ('CB-204', -5, 2, 'Corso Buenos Aires 23, 20124 Milano, Italy', [
        person('Marco Bianchi', '1979-10-30', 'MALE', 'Italian', 'it', 'YA4471023', '+39 3335557788', clinic=True,
               chronic='Asthma', meds='Salbutamol inhaler when needed'),
        person('Chiara Conti', '1983-05-14', 'FEMALE', 'Italian', 'it', 'YA4471088', '+39 3335557799')], None),
    ('DR-112', -3, 4, '7 Clifton Road, Bristol BS8 1AF, United Kingdom', [
        person('Emily Clarke', '1996-08-14', 'FEMALE', 'British', 'en', '533901274', '+44 7911123456', clinic=True,
               allergies='Ibuprofen (wheezing)', meds='Contraceptive pill'),
        person('Hannah Lewis', '1995-12-03', 'FEMALE', 'British', 'en', '533901288', '+44 7911123499')], None),
    ('CB-119', -3, 4, 'Via Garibaldi 18, 10122 Torino, Italy', [
        person('Francesca Rossi', '1986-03-22', 'FEMALE', 'Italian', 'it', 'YA1234501', '+39 3471112222'),
        person('Paolo Rossi', '1984-08-09', 'MALE', 'Italian', 'it', 'YA1234502', '+39 3471113333'),
        person('Giulia Rossi', '2017-06-18', 'FEMALE', 'Italian', 'it', 'YA1234567', clinic=True, child=True,
               allergies='Peanuts and tree nuts')], None),
    ('SR-220', -1, 9, 'ul. Długa 5, 80-831 Gdańsk, Poland', [
        person('Katarzyna Nowak', '1991-02-08', 'FEMALE', 'Polish', 'pl', 'PO1290000', '+48 601234567', clinic=True,
               meds='Folic acid 0.4 mg (pregnant, 22 weeks)'),
        person('Tomasz Nowak', '1989-11-27', 'MALE', 'Polish', 'pl', 'PO1290014', '+48 601234599')], None),
    ('DR-207', -2, 5, 'King Fahd Road, Riyadh, Saudi Arabia', [
        person('Fatima Al-Sayed', '1990-07-03', 'FEMALE', 'Saudi', 'ar', 'SA7781203', '+966 501234567'),
        person('Khalid Al-Sayed', '1986-01-15', 'MALE', 'Saudi', 'ar', 'SA7781190', '+966 501234500'),
        person('Yousef Al-Sayed', '2015-10-04', 'MALE', 'Saudi', 'ar', 'SA7781255', child=True)], None),
    ('SR-118', 0, 7, 'Rainbow Street 12, Amman, Jordan', [
        person('Omar Haddad', '1985-12-11', 'MALE', 'Jordanian', 'ar', 'JO5512398', '+962 791234567')], None),
    ('SR-410', -2, 8, 'Am Markt 2, 28195 Bremen, Germany', [
        person('Julia Fischer', '1988-04-27', 'FEMALE', 'German', 'de', 'C7JF20418', '+49 1609876543'),
        person('Noah Fischer', '2019-03-02', 'MALE', 'German', 'de', 'C7JF20433', clinic=True, child=True)], None),
    ('CB-310', -4, 3, 'ul. Floriańska 9, 31-019 Kraków, Poland', [
        person('Piotr Kowalski', '1972-05-21', 'MALE', 'Polish', 'pl', 'PO7745120', '+48 512345678', clinic=True,
               chronic='Kidney stones (2019)'),
        person('Agnieszka Kowalska', '1975-09-12', 'FEMALE', 'Polish', 'pl', 'PO7745136', '+48 512345690')], None),
    ('DR-101', -6, 0, 'Nevsky pr. 100, St Petersburg, Russia', [
        person('Olga Smirnova', '1981-09-25', 'FEMALE', 'Russian', 'ru', '719356284', '+7 9037654321', clinic=True),
        person('Maria Smirnova', '2012-02-14', 'FEMALE', 'Russian', 'ru', '719356299', child=True)], None),
    ('SR-412', -6, 2, '14 Kingsway, Manchester M19 2LL, United Kingdom', [
        person('James Wilson', '1965-05-09', 'MALE', 'British', 'en', '533481962', '+44 7700900123', clinic=True,
               allergies='Aspirin (wheezing)', chronic='Atrial fibrillation', meds='Warfarin 5 mg, bisoprolol 2.5 mg'),
        person('Margaret Wilson', '1967-02-19', 'FEMALE', 'British', 'en', '533481977', '+44 7700900124')], None),
    # ---- guests who already left (stay closed by the hotel; 'EARLY' = left before the planned day)
    ('DR-207', -25, -11, '3 Mill Lane, Cambridge CB2 1RX, United Kingdom', [
        person('Thomas Wright', '1959-08-22', 'MALE', 'British', 'en', '533120774', '+44 7722334455', clinic=True)],
     ('HOTEL', -11)),
    ('SR-120', -21, -9, '12 Rue de la République, 69002 Lyon, France', [
        person('Claire Dubois', '1983-11-05', 'FEMALE', 'French', 'en', '18FR33025', '+33 612345678', clinic=True),
        person('Julien Dubois', '1981-04-16', 'MALE', 'French', 'en', '18FR33041', '+33 612345699')], ('HOTEL', -9)),
    ('CB-112', -16, -4, 'Prospekt Mira 50, Moscow, Russia', [
        person('Dmitri Volkov', '1968-03-29', 'MALE', 'Russian', 'ru', '718220931', '+7 9265554433', clinic=True,
               chronic='Smoker (20 a day)')], ('EARLY', -10)),
    ('SR-322', -20, -13, 'Bergmannstraße 12, 10961 Berlin, Germany', [
        person('Lukas Weber', '1990-07-08', 'MALE', 'German', 'de', 'C2LW90708', '+49 1523456789', clinic=True)],
     ('HOTEL', -13)),
    ('DR-115', -15, -8, 'Hauptstraße 8, 69117 Heidelberg, Germany', [
        person('Emma Schulz', '1999-01-30', 'FEMALE', 'German', 'de', 'C5ES99013', '+49 1512233445', clinic=True),
        person('Lea Schulz', '2001-06-21', 'FEMALE', 'German', 'de', 'C5ES01062', '+49 1512233446')], ('HOTEL', -8)),
    ('SR-130', -19, -6, 'ul. Pushkina 22, Kazan, Russia', [
        person('Alexei Morozov', '1979-12-01', 'MALE', 'Russian', 'ru', '717443210', '+7 9171112233', clinic=True)],
     ('HOTEL', -6)),
    ('DR-305', -20, -12, 'Strandvejen 40, 2100 København, Denmark', [
        person('Ingrid Larsen', '1946-05-03', 'FEMALE', 'Danish', 'en', 'DK2045133', '+45 20123456', clinic=True,
               chronic='Osteoporosis', meds='Alendronate 70 mg once a week'),
        person('Erik Larsen', '1944-10-11', 'MALE', 'Danish', 'en', 'DK2045147', '+45 20123457')], ('HOTEL', -12)),
    # ---- a returning guest: Anna Müller was here last year too (same patient record, a second stay)
    ('SR-118', -380, -366, 'Leopoldstraße 41, 80802 München, Germany', [
        person('Anna Müller', '1992-03-14', 'FEMALE', 'German', 'de', 'C01X00T47', '+49 15122334455', clinic=True,
               allergies='Penicillin (rash)')], ('EARLY', -368)),
]
EMPTY_ROOMS = ['SR-101', 'SR-216', 'CB-111', 'CB-205', 'DR-110', 'DR-115', 'SR-120', 'SR-322', 'CB-112', 'SR-130',
               'DR-305']

# Resort employees (phone-number accounts made by the hotel); all three have used the clinic.
STAFF = [
    dict(name='Sara Hassan', dob='1999-11-20', sex='FEMALE', phone='+20 1001234567', passport='29911201234567',
         address='Staff housing, block B, room 305', room='305', allergies=None, chronic=None),
    dict(name='Mahmoud Fathy', dob='1994-04-04', sex='MALE', phone='+20 1112223344', passport='29404041234511',
         address='Staff housing, block A, room 112', room='112', allergies=None, chronic=None),
    dict(name='Youssef Adel', dob='1987-09-19', sex='MALE', phone='+20 1223334455', passport='28709191234522',
         address='Staff housing, block C, room 208', room='208', allergies='Sulfa drugs (rash)', chronic=None),
]

# =====================================================================================================================
# Medicines: a realistic resort-clinic formulary. batches: number, received, expiry (days from today), received on
# =====================================================================================================================
MEDS = [
    ('Paracetamol 500mg', 'TABLET', 100, [('PAR-2611', 300, 640, -40)]),
    ('Ibuprofen 400mg', 'TABLET', 60, [('IBU-2608', 200, 520, -40)]),
    ('Cetirizine 10mg', 'TABLET', 40, [('CET-2610', 100, 600, -40)]),
    ('Loperamide 2mg', 'TABLET', 40, [('LOP-2609', 120, 410, -40)]),
    ('Metoclopramide 10mg', 'TABLET', 20, [('MET-2607', 60, 380, -40)]),
    ('Hyoscine butylbromide 10mg', 'TABLET', 20, [('HYO-2605', 60, 300, -40)]),
    ('Dimenhydrinate 50mg', 'TABLET', 30, [('DIM-2612', 80, 700, -40)]),
    ('Amoxicillin/clavulanic acid 625mg', 'TABLET', 20, [('AMC-2606', 60, 260, -40)]),
    ('Azithromycin 500mg', 'TABLET', 10, [('AZI-2610', 30, 560, -40)]),
    ('Ciprofloxacin 500mg', 'TABLET', 10, [('CIP-2609', 30, 480, -40)]),
    ('Amlodipine 5mg', 'TABLET', 10, [('AML-2611', 30, 620, -40)]),
    ('Omeprazole 20mg', 'CAPSULE', 20, [('OME-2608', 56, 430, -40)]),
    ('Oral rehydration salts', 'SYRUP', 30, [('ORS-2612', 100, 720, -40)]),
    ('Paracetamol syrup 120mg/5ml', 'SYRUP', 5, [('PSY-2607', 12, 330, -40)]),
    ('Hydrocortisone 1% cream', 'CREAM_OINTMENT', 10, [('HYC-2609', 24, 450, -40)]),
    ('Silver sulfadiazine 1% cream', 'CREAM_OINTMENT', 5, [('SSD-2606', 10, 280, -40)]),
    ('Fusidic acid 2% cream', 'CREAM_OINTMENT', 5, [('FUS-2608', 12, 400, -40)]),
    ('Diclofenac 1% gel', 'CREAM_OINTMENT', 10, [('DGE-2610', 20, 540, -40)]),
    ('Ofloxacin 0.3% ear drops', 'DROPS', 5, [('OFL-2607', 12, 360, -40)]),
    ('Chloramphenicol 0.5% eye drops', 'DROPS', 5, [('CHL-2605', 10, 210, -40)]),
    ('Salbutamol 100mcg inhaler', 'INHALER', 4, [('SAL-2606', 6, 250, -40)]),
    ('Adrenaline 1mg/ml', 'INJECTION', 5, [('ADR-2609', 10, 470, -40)]),
    ('Hydrocortisone 100mg', 'INJECTION', 5, [('HCI-2602', 8, 45, -40)]),        # expires in 45 days
    ('Diclofenac 75mg/3ml', 'INJECTION', 10, [('DIC-2608', 20, 420, -40)]),
    ('Chlorphenamine 10mg/ml', 'INJECTION', 5, [('CPM-2610', 10, 560, -40)]),
]
BATCH_OF = {name: batches[0][0] for name, _, _, batches in MEDS}

# =====================================================================================================================
# Visits. day/time = when; vit = (temp, sys, dia, pulse, resp, spo2, weight); rx = (medicine, quantity, dose, how often,
# days); fu = (day, time, reason, status) the follow-up planned at this visit; seen_fu = this visit completes a follow-up
# planned at the visit 'seen_fu'; emergency = True for a visit outside the hours after an emergency report.
# =====================================================================================================================
V = []


def visit(key, who, day, time, cls, complaint, diagnosis, status='CONFIRMED', history=None, exam=None, treatment=None,
          instructions=None, notes=None, vit=None, rx=(), fu=None, seen_fu=None, emergency=False):
    V.append(dict(key=key, who=who, day=day, time=time, cls=cls, complaint=complaint, diagnosis=diagnosis, status=status,
                  history=history, exam=exam, treatment=treatment, instructions=instructions, notes=notes, vit=vit,
                  rx=list(rx), fu=fu, seen_fu=seen_fu, emergency=emergency))


visit('ingrid', 'Ingrid Larsen', -15, '07:55', 'Injury / Trauma',
      'Fell in the bathroom at night, cut above the left eyebrow',
      'Laceration of the forehead after a fall, no head injury signs', emergency=True,
      history='Got up at night, slipped on the wet floor. Did not lose consciousness. Takes alendronate for osteoporosis.',
      exam='2 cm clean cut above the left eyebrow. Alert and oriented, pupils equal, no neck pain, moves all limbs. '
           'Wrists and hips not tender.',
      treatment='Wound cleaned, closed with skin strips, dressing.',
      instructions='Keep the strips dry for 5 days. Come back or call at once if headache, vomiting or drowsiness.',
      notes='Night nurse called the doctor (emergency report). Husband stays with her today.',
      vit=(36.6, 138, 82, 84, 16, 98, 61.0), rx=[('Paracetamol 500mg', 10, '1 g', 'every 6 hours when needed', 3)])
visit('thomas', 'Thomas Wright', -14, '10:00', 'Gastrointestinal',
      "Watery diarrhoea 6 times since last night and stomach cramps", "Traveller's diarrhoea",
      history='Ate at a street restaurant in town two days ago. No blood in the stool. No fever.',
      exam='Mildly dry mouth, soft abdomen, slightly tender all over, active bowel sounds.',
      treatment='Oral rehydration, loperamide, hyoscine for the cramps.',
      instructions='Drink at least 3 litres a day, small light meals. Come back at once if blood in the stool or high fever.',
      vit=(37.4, 118, 76, 96, 16, 98, 81.0),
      rx=[('Oral rehydration salts', 6, '1 sachet in 200 ml water', 'after each loose stool', 2),
          ('Loperamide 2mg', 8, '2 tablets first, then 1', 'after each loose stool, max 8 a day', 2),
          ('Hyoscine butylbromide 10mg', 9, '1 tablet', '3 times a day', 3)],
      fu=(-12, '10:00', 'Check hydration and the diarrhoea', 'COMPLETED'))
visit('thomas2', 'Thomas Wright', -12, '10:00', 'Gastrointestinal',
      "Follow-up of traveller's diarrhoea – one soft stool since yesterday", "Traveller's diarrhoea – getting better",
      exam='Well hydrated, abdomen soft and not tender.', instructions='Stop loperamide when the stool is normal again.',
      vit=(36.8, 122, 78, 78, 14, 99, 81.0), seen_fu='thomas')
visit('lukas', 'Lukas Weber', -17, '10:30', 'Injury / Trauma',
      'Stepped on a sea urchin while snorkelling, black spines in the right heel', 'Sea urchin spine injury, right heel',
      exam='About 10 small black spines in the heel, no redness yet. Foot moves normally.',
      treatment='Foot in hot water (45 °C) for 30 minutes, visible spines removed with forceps, wound cleaned.',
      instructions='Hot foot baths twice a day; reef shoes in the sea. Come back if the heel gets red, hot or swollen.',
      vit=(36.7, 126, 80, 76, 14, 99, 79.0),
      rx=[('Fusidic acid 2% cream', 1, 'thin layer', 'twice a day', 5),
          ('Ibuprofen 400mg', 10, '400 mg', 'every 8 hours with food when needed', 3)])
visit('claire', 'Claire Dubois', -18, '18:30', 'Skin & Allergy',
      'Itchy red rash on both forearms after a massage in the hotel spa', 'Contact dermatitis (massage oil)',
      exam='Red, slightly raised rash on both forearms, no blisters, no fever.',
      treatment='Hydrocortisone cream and an allergy tablet.',
      instructions='Avoid that massage oil; wash the skin with water only.', vit=(36.7, 115, 72, 74, 14, 99, 64.0),
      rx=[('Hydrocortisone 1% cream', 1, 'thin layer', 'twice a day', 5),
          ('Cetirizine 10mg', 7, '10 mg', 'once a day in the evening', 7)])
visit('sara', 'Sara Hassan', -12, '09:00', 'Respiratory', 'Sore throat and blocked nose for two days',
      'Common cold (viral upper respiratory infection)',
      exam='Red throat without white spots, no fever, lungs clear.',
      instructions='Warm drinks, rest after the shift; antibiotics are not needed.', vit=(37.1, 112, 70, 80, 15, 99, 58.0),
      rx=[('Paracetamol 500mg', 10, '1 g', 'every 6 hours when needed', 3)])
visit('emma', 'Emma Schulz', -12, '19:00', 'Heat-related',
      'Painful red skin on the back and shoulders after a day on the boat, small blisters',
      'Sunburn, partly second degree (small blisters on the shoulders)',
      exam='Red, hot skin on back and shoulders, a few small blisters, no fever, drinks well.',
      treatment='Cool compresses, cream on the blistered areas.',
      instructions='No sun for 3 days, loose cotton clothes, drink 2–3 litres a day. Do not open the blisters.',
      vit=(37.2, 110, 68, 88, 15, 99, 57.0),
      rx=[('Silver sulfadiazine 1% cream', 1, 'thin layer on the blisters', 'once a day', 5),
          ('Paracetamol 500mg', 10, '1 g', 'every 6 hours when needed', 3)])
visit('dmitri', 'Dmitri Volkov', -10, '17:30', 'Cardiac',
      'Pressure in the middle of the chest for 40 minutes while walking on the beach', 'Suspected acute coronary syndrome',
      status='PROVISIONAL', emergency=True,
      history='Smokes 20 cigarettes a day. Father had a heart attack at 60. Never had chest pain before.',
      exam='Pale and sweating. Heart sounds normal, lungs clear. ECG: ST depression in V4–V6.',
      treatment='Aspirin chewed, oxygen, IV line. Transferred by ambulance to the general hospital (cardiology).',
      notes='Emergency report from the beach (evening nurse). Hospital informed by phone; ECG copy went with him. '
            'The hotel closed his stay the same evening.',
      vit=(36.8, 158, 96, 104, 22, 94, 92.0))
visit('mahmoud', 'Mahmoud Fathy', -9, '10:00', 'Injury / Trauma', 'Cut on the sole of the right foot from coral, about 3 cm',
      'Laceration of the right foot',
      history='Lifeguard, stepped on coral during a rescue drill. Tetanus vaccine 2023.',
      exam='3 cm clean cut on the sole, no coral pieces left, foot moves normally.',
      treatment='Wound cleaned, 3 stitches, dressing.', instructions='Keep the foot dry; no swimming for 7 days.',
      vit=(36.9, 124, 80, 82, 14, 99, 78.0), rx=[('Paracetamol 500mg', 10, '1 g', 'every 6 hours when needed', 3)],
      fu=(-2, '09:30', 'Take out the stitches', 'COMPLETED'))
visit('mahmoud2', 'Mahmoud Fathy', -2, '09:30', 'Injury / Trauma', 'Stitch removal, right foot',
      'Healed laceration of the right foot', exam='Wound closed, no redness. 3 stitches removed.',
      instructions='Back to work; reef shoes on the reef.', seen_fu='mahmoud')
visit('alexei', 'Alexei Morozov', -9, '18:00', 'Injury / Trauma',
      'Twisted the right ankle getting off the snorkelling boat', 'Sprain of the right ankle (grade 1)',
      exam='Swelling over the outer ankle, can walk 4 steps, no bone tenderness (Ottawa rules negative).',
      treatment='Ice, elastic bandage.', instructions='Rest, ice 20 minutes 3 times a day, keep the foot up.',
      vit=(36.6, 128, 82, 80, 14, 99, 84.0),
      rx=[('Ibuprofen 400mg', 12, '400 mg', 'every 8 hours with food', 4),
          ('Diclofenac 1% gel', 1, 'thin layer', '3 times a day', 5)])
visit('youssef', 'Youssef Adel', -7, '18:30', 'Injury / Trauma', 'Burn on the back of the left hand from hot oil in the kitchen',
      'Superficial partial-thickness burn (about 1% of the body)',
      exam='Red, painful skin with two small blisters, 5 × 4 cm.',
      treatment='Cooled under running water for 20 minutes, non-stick dressing, fusidic acid cream.',
      instructions='No kitchen work with this hand for 3 days. Keep the dressing clean and dry.',
      notes='Allergic to sulfa drugs – silver sulfadiazine NOT used.', vit=(36.8, 128, 82, 88, 15, 99, 84.0),
      rx=[('Fusidic acid 2% cream', 1, 'thin layer under the dressing', 'once a day', 5),
          ('Paracetamol 500mg', 8, '1 g', 'every 6 hours when needed', 2)],
      fu=(-4, '18:30', 'Change the dressing and check the burn', 'COMPLETED'))
visit('youssef2', 'Youssef Adel', -4, '18:30', 'Injury / Trauma', 'Dressing change, burn on the left hand',
      'Burn healing well', exam='Blisters dry, no signs of infection.', instructions='Keep the cream for 2 more days.',
      seen_fu='youssef')
visit('hans', 'Hans Becker', -6, '18:00', 'Heat-related', 'Dizziness and weakness after three hours in the sun with little water',
      'Heat exhaustion with dehydration',
      history='Diabetes type 2 and high blood pressure. Skipped lunch, took ramipril this morning.',
      exam='Dry mouth, skin warm. Blood sugar 7.8 mmol/l. No confusion.',
      treatment='Rest in the cool room, oral rehydration (1.5 litres in 2 hours).',
      instructions='Drink 2–3 litres a day; metformin with meals; avoid the sun from 11:00 to 16:00.',
      vit=(37.9, 100, 62, 108, 20, 97, 88.0),
      rx=[('Oral rehydration salts', 6, '1 sachet in 200 ml water', '3 times a day', 2)],
      fu=(-4, '10:00', 'Check blood pressure and blood sugar', 'COMPLETED'))
visit('hans2', 'Hans Becker', -4, '10:00', 'Heat-related', 'Check of blood pressure and blood sugar after heat exhaustion',
      'Heat exhaustion – recovered', exam='Feels well. Blood sugar 6.9 mmol/l fasting.',
      instructions='Keep drinking enough; continue his own medicines.', vit=(36.7, 132, 80, 76, 14, 98, 88.0),
      seen_fu='hans')
visit('olga', 'Olga Smirnova', -4, '09:00', 'Respiratory', 'Sore throat and dry cough for three days', 'Viral pharyngitis',
      exam='Red throat, no white spots, small soft neck lymph nodes. Lungs clear.',
      instructions='Warm drinks, rest; antibiotics are not needed.', vit=(37.8, 112, 70, 90, 16, 98, 61.0),
      rx=[('Paracetamol 500mg', 10, '1 g', 'every 6 hours when needed', 3)],
      fu=(-2, '18:00', 'Check the throat', 'MISSED'))
visit('marco', 'Marco Bianchi', -4, '09:30', 'Respiratory', 'Wheezing and short of breath at night, the inhaler is empty',
      'Asthma attack, mild', history='Asthma since childhood. Forgot to bring a new inhaler.',
      exam='Wheeze in both lungs, speaks in full sentences.',
      treatment='4 puffs of salbutamol with a spacer in the clinic – better after 15 minutes.',
      instructions='Avoid the smoking area. Come at once if the inhaler does not help.',
      vit=(36.9, 130, 84, 102, 22, 95, 86.0),
      rx=[('Salbutamol 100mcg inhaler', 1, '2 puffs', 'every 4–6 hours when needed', 7)],
      fu=(1, '09:30', 'Check the lungs before the flight home', 'UPCOMING'))
visit('piotr', 'Piotr Kowalski', -3, '09:00', 'Gastrointestinal', 'Strong pain in the right side, going down to the groin, since 5 a.m.',
      'Renal colic (kidney stone suspected)', status='PROVISIONAL',
      history='Kidney stones in 2019. Drank little water in the heat.',
      exam='Restless, tender right loin, abdomen soft. Urine dipstick: blood ++.',
      treatment='Diclofenac 75 mg injection – pain much better after 30 minutes.',
      instructions='Drink 3 litres a day. Go to the hospital at once if fever, vomiting or the pain comes back strongly.',
      vit=(36.9, 146, 90, 98, 18, 98, 90.0),
      rx=[('Diclofenac 75mg/3ml', 1, '75 mg into the muscle', 'once', 1),
          ('Hyoscine butylbromide 10mg', 9, '1 tablet', '3 times a day', 3)],
      fu=(-1, '19:30', 'Check the pain and the urine test', 'COMPLETED'))
visit('piotr2', 'Piotr Kowalski', -1, '19:30', 'Gastrointestinal', 'Check after renal colic – no pain since yesterday',
      'Renal colic – settled', exam='Not tender. Urine dipstick: trace of blood.',
      instructions='See his urologist at home; keep drinking 3 litres a day.', vit=(36.7, 128, 80, 74, 14, 99, 90.0),
      seen_fu='piotr')
visit('james', 'James Wilson', -3, '18:00', 'Injury / Trauma', 'Fell on the wet pool deck, painful left wrist',
      'Sprain of the left wrist – fracture not ruled out', status='PROVISIONAL',
      history='Takes warfarin (blood thinner) – higher risk of bleeding. Allergic to aspirin.',
      exam='Swollen and tender left wrist, bruising, no deformity, fingers move normally.',
      treatment='Elastic bandage and sling. X-ray at the general hospital advised (went the same evening).',
      instructions='Paracetamol only – no ibuprofen or aspirin with warfarin. Keep the arm up.',
      vit=(36.6, 142, 88, 76, 14, 98, 90.0), rx=[('Paracetamol 500mg', 12, '1 g', 'every 6 hours when needed', 3)],
      fu=(-1, '10:30', 'Check the wrist and the X-ray result', 'COMPLETED'))
visit('james2', 'James Wilson', -1, '10:30', 'Injury / Trauma', 'Wrist check – X-ray from the hospital shows no fracture',
      'Sprain of the left wrist', exam='Less swelling, moves the wrist with little pain.',
      instructions='Bandage for 5 more days; no swimming with the bandage.', seen_fu='james')
visit('emily', 'Emily Clarke', -2, '10:30', 'Skin & Allergy', 'Jellyfish sting on the left leg, burning pain',
      'Jellyfish sting', exam='Red lines on the left calf, no swelling of the lips or face, breathing normal.',
      treatment='Rinsed with sea water, tentacle pieces removed, hot water soak 20 minutes.',
      instructions='Cream twice a day; allergy tablet at night for the itch. Come back if the area gets hot or swollen.',
      vit=(36.7, 116, 74, 82, 14, 99, 59.0),
      rx=[('Hydrocortisone 1% cream', 1, 'thin layer', 'twice a day', 5),
          ('Cetirizine 10mg', 5, '10 mg', 'once a day in the evening', 5)])
visit('lena', 'Lena Müller', -2, '19:00', 'Other', 'Pain in the right ear since this morning, swims a lot',
      'Otitis externa (swimmer\'s ear), right', exam='Ear canal red and swollen, eardrum normal. No fever.',
      instructions='Ear drops 3 times a day; keep the ear dry – no diving for 5 days.', vit=(37.0, None, None, 96, 20, 99, 21.0),
      rx=[('Ofloxacin 0.3% ear drops', 1, '5 drops in the right ear', 'twice a day', 7),
          ('Paracetamol syrup 120mg/5ml', 1, '10 ml', 'every 6 hours when needed', 3)],
      fu=(1, '10:00', 'Check the ear', 'UPCOMING'))
visit('giulia', 'Giulia Rossi', -2, '20:45', 'Skin & Allergy', 'Swollen lips and itchy rash after a dessert with nuts',
      'Allergic reaction to nuts (no anaphylaxis)', emergency=True,
      history='Known peanut and tree-nut allergy. The dessert at the buffet had hazelnut cream.',
      exam='Lips swollen, hives on the neck and arms. Breathing normal, no wheeze, voice normal.',
      treatment='Chlorphenamine injection. Observed in the clinic for 2 hours – swelling went down. Adrenaline ready, not needed.',
      instructions='Allergy tablet for 3 days. The parents told the restaurant manager; food labels to be checked.',
      notes='Mother reported it from the room portal; doctor called back at once.',
      vit=(36.9, 100, 62, 104, 22, 99, 24.0),
      rx=[('Chlorphenamine 10mg/ml', 1, '2.5 mg into the muscle', 'once', 1),
          ('Cetirizine 10mg', 3, '5 mg (half a tablet)', 'once a day', 3)])
visit('ivan', 'Ivan Petrov', -1, '18:30', 'Cardiac', 'Headache; forgot his blood pressure tablets at home, 168/102 at the hotel pharmacy',
      'High blood pressure without his usual medicine', history='Amlodipine 5 mg at home, pack left in Moscow.',
      exam='No chest pain, no weakness, no vision problems. Heart and lungs normal.',
      treatment='Amlodipine restarted.', instructions='One tablet every morning; less salt; check again in 3 days.',
      vit=(36.6, 168, 102, 82, 16, 98, 95.0), rx=[('Amlodipine 5mg', 7, '5 mg', 'once a day in the morning', 7)],
      fu=(2, '09:30', 'Blood pressure check', 'UPCOMING'))
visit('noah', 'Noah Fischer', -1, '09:00', 'Gastrointestinal', 'Vomited 4 times since the night, then loose stools; fever 38.4',
      'Acute gastroenteritis, mild dehydration',
      exam='Tired but alert, moist tongue, cries with tears, abdomen soft. Weight 18 kg.',
      treatment='Oral rehydration in small sips – kept it down in the clinic.',
      instructions='5 ml of rehydration drink every 5 minutes, then more. Come at once if he stops drinking, is very '
                   'sleepy or has no wet nappy / no urine for 6 hours.',
      vit=(38.4, None, None, 128, 26, 99, 18.0),
      rx=[('Oral rehydration salts', 6, '1 sachet in 200 ml water', 'in small sips through the day', 2),
          ('Paracetamol syrup 120mg/5ml', 1, '7.5 ml', 'every 6 hours when needed', 3)],
      fu=(0, '18:00', 'Check drinking and the diarrhoea', 'UPCOMING'))

BOOKINGS = [  # patients booked in the portal / the nurse booked for them (not planned at a visit)
    dict(who='Katarzyna Nowak', source='PATIENT_BOOKING', day=1, time='09:00',
         reason='Nausea in the mornings, 22 weeks pregnant – would like a check', status='UPCOMING', made=(-1, '20:15')),
    dict(who='Anna Müller', source='PATIENT_BOOKING', day=1, time='18:00',
         reason='Sunburn on the shoulders, very sore', status='REQUESTED', made=(0, '08:40')),
]

EMERGENCIES = [  # all closed; open emergencies are made by the people using the demo
    dict(type='Fall / injury', location='Desert Rose Hotel – room DR-305',
         desc='Older lady fell in the bathroom, cut above the eye, awake and talking', role='NURSE', by='nurse3',
         name='Nurse Rania Mostafa', patient='Ingrid Larsen', day=-15, at='07:40', ack=2, way=3, done=45,
         status='COMPLETED'),
    dict(type='Chest pain', location='Coral Bay Hotel – beach, next to the pier',
         desc='Guest about 58, chest pain and sweating for half an hour', role='NURSE', by='nurse2',
         name='Nurse Salma Adel', patient='Dmitri Volkov', day=-10, at='17:15', ack=1, way=2, done=75,
         status='COMPLETED'),
    dict(type='Allergic reaction', location='Coral Bay Hotel – room CB-119',
         desc='My daughter ate a dessert with nuts, her lips are swollen', role='PATIENT', by='cb-119',
         name='Francesca Rossi', patient='Giulia Rossi', phone='+39 3471112222', day=-2, at='20:38', ack=1, way=2,
         done=140, status='COMPLETED'),
    dict(type='Medical emergency', location='Desert Rose Hotel – room DR-112',
         desc='The jellyfish sting from this morning is very itchy, I cannot sleep', role='PATIENT', by='dr-112',
         name='Emily Clarke', patient='Emily Clarke', phone='+44 7911123456', day=-2, at='23:10', status='DECLINED',
         advice='This is not an emergency: itching after a sting is normal. Put the cream on again and take the allergy '
                'tablet now. Come to the clinic tomorrow 09:00–11:00 if the skin is swollen, hot or the itch is worse.',
         declined=4),
]


def intake(yes, women=True):
    """yes = {question number: details or None}; every other question NO (29–30 only for women)."""
    result = {}
    for n in range(1, 32):
        if n in (29, 30) and not women:
            continue
        result[str(n)] = {'answer': 'YES', 'details': yes[n]} if n in yes else {'answer': 'NO', 'details': None}
    return json.dumps(result, ensure_ascii=False)


INTAKES = [  # (patient, language, day, time, answers, by: 'nurse' = entered at the visit / room login = sent from the portal)
    ('Lena Müller', 'de', -2, '18:55', intake({12: 'Ohrenschmerzen rechts', 31: 'Reiseversicherung ADAC'}, women=False), 'nurse'),
    ('Anna Müller', 'de', 0, '08:35', intake({9: 'Sonnenbrand Schultern', 14: 'Penicillin – Ausschlag', 15: None,
                                              31: 'Reiseversicherung ADAC'}), 'sr-214'),
    ('Katarzyna Nowak', 'pl', -1, '20:10', intake({6: 'Nudności rano', 19: 'Kwas foliowy 0,4 mg', 29: '22 tydzień',
                                                   31: 'Ubezpieczenie podróżne PZU'}), 'sr-220'),
    ('James Wilson', 'en', -3, '17:55', intake({11: 'Fall on the pool deck, left wrist', 14: 'Aspirin – wheezing', 16: None,
                                                19: 'Warfarin 5 mg, bisoprolol 2.5 mg', 20: 'Warfarin', 23: 'Atrial fibrillation',
                                                28: 'Knee replacement 2018', 31: 'Travel insurance (AXA)'}, women=False), 'nurse'),
    ('Hans Becker', 'de', -6, '17:55', intake({8: 'Schwindel', 9: 'Nach drei Stunden Sonne', 19: 'Metformin 1000 mg, Ramipril 5 mg',
                                               21: None, 22: None, 31: 'Allianz Reiseversicherung'}, women=False), 'nurse'),
    ('Marco Bianchi', 'it', -4, '09:25', intake({3: 'Fiato corto di notte', 19: 'Salbutamolo spray', 24: None,
                                                 31: 'Assicurazione viaggio Allianz'}, women=False), 'nurse'),
    ('Ivan Petrov', 'ru', -1, '18:25', intake({8: 'Головная боль', 19: 'Амлодипин 5 мг (забыл дома)', 21: None,
                                               31: 'Страховка Ингосстрах'}, women=False), 'nurse'),
    ('Piotr Kowalski', 'pl', -3, '08:55', intake({5: 'Silny ból prawego boku', 27: 'Kamica nerkowa 2019',
                                                  31: 'Ubezpieczenie podróżne Warta'}, women=False), 'nurse'),
    ('Noah Fischer', 'de', -1, '08:55', intake({1: '38,4 °C', 6: 'Erbrechen 4-mal', 7: None, 31: 'HUK Reiseversicherung'},
                                               women=False), 'nurse'),
]


# =====================================================================================================================
# Checks – the rules of the clinic, before anything is written
# =====================================================================================================================
def check():
    patients = {p['name'] for _, _, _, _, people, _ in ROOMS for p in people if p['clinic']} | {s['name'] for s in STAFF}
    taken = Counter()
    for v in V:
        assert v['who'] in patients, f"{v['who']} has a visit but no patient record"
        if not v['emergency']:
            assert v['time'] in SLOTS, f"{v['key']}: {v['time']} is outside the clinic hours"
            taken[(v['day'], v['time'])] += 1
    for v in V:
        if v['fu']:
            day, time, _, status = v['fu']
            assert time in SLOTS, f"{v['key']}: follow-up {time} outside the hours"
            if status != 'COMPLETED':  # a completed follow-up is the visit already counted above
                taken[(day, time)] += 1
    for b in BOOKINGS:
        taken[(b['day'], b['time'])] += 1
    double = [k for k, n in taken.items() if n > 1]
    assert not double, f'two patients in one slot: {double}'
    for v in V:
        if v['seen_fu']:
            planned = next(x for x in V if x['key'] == v['seen_fu'])['fu']
            assert (planned[0], planned[1]) == (v['day'], v['time']), f"{v['key']} is not at its follow-up time"
    stock = {b[0]: b[1] for _, _, _, batches in MEDS for b in batches}
    for v in V:
        for med, qty, *_ in v['rx']:
            stock[BATCH_OF[med]] -= qty
    assert all(n >= 0 for n in stock.values()), stock
    assert len([e for e in EMERGENCIES if e['day'] == 0]) == 0, 'no emergency today'
    return stock


left = check()

# =====================================================================================================================
# SQL
# =====================================================================================================================
w("""-- =====================================================================================================
-- Realistic demo data (owner: Hagar, Dec 2026) – REPLACES the demo data of V900–V905.
-- The doctor found the old demo unrealistic (e.g. four emergencies on one day). This is one consistent picture of
-- a Red Sea resort clinic: 1 doctor, 3 nurses, clinic hours 09–11 and 18–20, three hotels, 13 rooms checked in
-- now, about 1–2 visits a day for three weeks, 4 emergencies in three weeks (none open), stock that matches every
-- prescription. Only guests who USED the clinic are patients; their families exist only in the hotel's stays.
-- SYNTHETIC: every name, phone, passport and story is made up. Dates count from the day the database is created.
-- Generated by backend/tools/generate_realistic_demo.py – change the script, not this file.
-- Log in: doctor / nurse / nurse2 / nurse3 / hotel / sunrise / coralbay / desertrose – rooms e.g. SR-214, CB-119,
-- SR-410 – employees +201001234567 – all with the password 1234.
-- =====================================================================================================

-- ---------- 1) Remove the old demo data (staff accounts, clinic hours and case types stay) ----------
DELETE FROM stock_movements;
DELETE FROM prescriptions;
DELETE FROM vital_signs;
UPDATE encounters SET follow_up_id = NULL;
UPDATE follow_ups SET encounter_id = NULL, rebooked_as = NULL;
DELETE FROM follow_ups;
DELETE FROM encounters;
DELETE FROM emergency_alerts;
DELETE FROM intake_forms;
DELETE FROM password_reset_requests;
UPDATE guest_stays SET guardian_stay_id = NULL;
DELETE FROM guest_stays;
UPDATE users SET patient_id = NULL;
DELETE FROM users WHERE role = 'PATIENT';
DELETE FROM patients;
DELETE FROM medication_batches;
DELETE FROM medications;
""")

# ---- patients: only people who used the clinic
w('-- ---------- 2) Clinic patients – only guests and employees who used the clinic ----------')
rows = []
seen = set()
for room, arr, dep, address, people, out_ in ROOMS:
    if out_ and out_[1] < -300:  # last year's stay: the patient record is the one of this year
        continue
    for p in people:
        if not p['clinic'] or p['name'] in seen:
            continue
        seen.add(p['name'])
        rows.append(dict(full_name=p['name'], date_of_birth=p['dob'], sex=p['sex'], nationality=p['nat'],
                         phone=p['phone'] or people[0]['phone'], address=address, patient_type='GUEST',
                         place_of_stay=HOTELS[room[:2]], room=room[3:], allergies=p['allergies'],
                         chronic_diseases=p['chronic'], current_medicines=p['meds'], language=p['lang'],
                         arrival_date=D(arr), departure_date=D(out_[1] if out_ else dep), passport_number=p['passport'],
                         created_at=TS(next((v['day'] for v in V if v['who'] == p['name']), arr), '08:00')))
for s in STAFF:
    rows.append(dict(full_name=s['name'], date_of_birth=s['dob'], sex=s['sex'], nationality='Egyptian', phone=s['phone'],
                     address=s['address'], patient_type='STAFF', place_of_stay='Staff housing', room=s['room'],
                     allergies=s['allergies'], chronic_diseases=s['chronic'], current_medicines='None', language='ar',
                     arrival_date=None, departure_date=None, passport_number=s['passport'], created_at=TS(-60, '09:00')))
insert('patients', rows)

# ---- room logins + employee accounts
w('-- ---------- 3) Room logins (opened by the hotel at check-in, password 1234) and employee accounts ----------')
rows = []
for room, arr, dep, address, people, out_ in ROOMS:
    if out_:
        continue
    rows.append(dict(full_name=people[0]['name'], username=room.lower(), password_hash=HASH_1234, role='PATIENT',
                     active=True, check_out_date=D(dep), must_change_password=False))
for room in EMPTY_ROOMS:
    rows.append(dict(full_name=f'Room {room}', username=room.lower(), password_hash='!', role='PATIENT', active=False,
                     check_out_date=None, must_change_password=False))
insert('users', rows)
insert('users', [dict(full_name=s['name'], username=s['phone'].replace(' ', ''), password_hash=HASH_1234, role='PATIENT',
                      phone_number=s['phone'].replace(' ', ''), patient_id=pid(s['name']), must_change_password=False)
                 for s in STAFF])

# ---- stays: every person the hotel checked in (main guest first, then companions; children linked to the main guest)
w('-- ---------- 4) Hotel stays – EVERY person checked in (families included); patient_id only for clinic patients ----------')
for room, arr, dep, address, people, out_ in ROOMS:
    rows = []
    for i, p in enumerate(people):
        rows.append(dict(patient_id=pid(p['name']) if p['clinic'] else None,
                         room_account_id=uid(room.lower()), room=room, hotel=HOTELS[room[:2]],
                         arrival_date=D(arr), planned_departure=D(dep), checked_in_at=TS(arr, '14:00'),
                         checked_out_at=TS(out_[1], '19:00' if out_[0] == 'EARLY' else '11:00') if out_ else None,
                         check_out_type=out_[0] if out_ else None,
                         full_name=p['name'], date_of_birth=p['dob'], sex=p['sex'], nationality=p['nat'],
                         phone=p['phone'], address=address, language=p['lang'], main_guest=(i == 0),
                         passport_number=p['passport']))
    insert('guest_stays', rows)
    for p in people:
        if p['child']:
            w(f"UPDATE guest_stays SET guardian_stay_id = (SELECT g.id FROM guest_stays g WHERE g.room = {q(room)} "
              f"AND g.main_guest = TRUE AND g.arrival_date = {D(arr).sql}) "
              f"WHERE full_name = {q(p['name'])} AND room = {q(room)};")
    w('')
# a stay that ended is not a room login any more (rooms of guests who left are in the empty list)

# ---- medicines and batches
w('-- ---------- 5) Medicines (resort-clinic formulary) and batches – quantity left after every prescription ----------')
insert('medications', [dict(name=n, type=t, min_quantity=m) for n, t, m, _ in MEDS])
insert('medication_batches', [dict(medication_id=mid(n), batch_number=b[0], quantity=left[b[0]], expiry_date=D(b[2]))
                              for n, _, _, batches in MEDS for b in batches])

# ---- visits
w('-- ---------- 6) Visits with vital signs and prescriptions ----------')
DOCTOR = uid('doctor')


def eid(v):
    return Raw(f"(SELECT id FROM encounters WHERE complaint = {q(v['complaint'])} AND patient_id = {pid(v['who']).sql})")


for v in sorted(V, key=lambda x: (x['day'], x['time'])):
    insert('encounters', [dict(patient_id=pid(v['who']), doctor_id=DOCTOR,
                               classification_id=sel('classifications', 'name', v['cls']),
                               visit_datetime=TS(v['day'], v['time']), complaint=v['complaint'], history=v['history'],
                               examination=v['exam'], diagnosis=v['diagnosis'], diagnosis_status=v['status'],
                               treatment=v['treatment'], instructions=v['instructions'], notes=v['notes'])])
    if v['vit']:
        t, sy, di, pu, rr, sp, wt = v['vit']
        insert('vital_signs', [dict(encounter_id=eid(v), temperature=t, systolic=sy, diastolic=di, pulse=pu,
                                    respiratory_rate=rr, spo2=sp, weight=wt)])
    if v['rx']:
        insert('prescriptions', [dict(encounter_id=eid(v), medication_id=mid(m), quantity=qty, dose=dose, frequency=fr,
                                      duration_days=days) for m, qty, dose, fr, days in v['rx']])

# ---- follow-ups planned at visits + bookings
w('-- ---------- 7) Follow-ups planned at a visit, and appointments booked in the portal ----------')
rows = []
for v in V:
    if v['fu']:
        day, time, reason, status = v['fu']
        rows.append(dict(patient_id=pid(v['who']), encounter_id=eid(v), source='ENCOUNTER', appointment_date=D(day),
                         appointment_time=time, reason=reason, status=status, booked_slot=SLOT(day, time),
                         created_at=TS(v['day'], v['time'])))
for b in BOOKINGS:
    rows.append(dict(patient_id=pid(b['who']), encounter_id=None, source=b['source'], appointment_date=D(b['day']),
                     appointment_time=b['time'], reason=b['reason'], status=b['status'], booked_slot=SLOT(b['day'], b['time']),
                     created_at=TS(*b['made'])))
insert('follow_ups', rows)
for v in V:
    if v['seen_fu']:
        planned = next(x for x in V if x['key'] == v['seen_fu'])
        w(f"UPDATE encounters SET follow_up_id = (SELECT id FROM follow_ups WHERE patient_id = {pid(planned['who']).sql} "
          f"AND booked_slot = {SLOT(v['day'], v['time']).sql}) WHERE id = {eid(v).sql};")
w('')

# ---- stock movements
w('-- ---------- 8) Stock movements: every delivery and every prescription ----------')
insert('stock_movements', [dict(batch_id=bid(b[0]), type='RECEIVED', quantity=b[1], user_id=uid('nurse'), prescription_id=None,
                                note='Delivery from the pharmacy wholesaler', created_at=TS(b[3], '09:00'))
                           for _, _, _, batches in MEDS for b in batches])
moves = []
for v in V:
    for m, qty, *_ in v['rx']:
        moves.append(dict(batch_id=bid(BATCH_OF[m]), type='DISPENSED', quantity=-qty, user_id=DOCTOR,
                          prescription_id=Raw(f"(SELECT id FROM prescriptions WHERE encounter_id = {eid(v).sql} "
                                              f"AND medication_id = {mid(m).sql})"),
                          note='Prescription', created_at=TS(v['day'], v['time'])))
insert('stock_movements', moves)

# ---- intake forms
w('-- ---------- 9) Intake forms: entered by the nurse at the visit, or sent by the guest from the room portal ----------')
rows = []
for who, lang, day, time, answers, by in INTAKES:
    portal = by != 'nurse'
    verified = portal and who == 'Katarzyna Nowak'  # Anna's form (sent this morning) still waits for the nurse
    rows.append(dict(patient_id=pid(who), language=lang, signed_date=D(day), entered_by=uid(by), created_at=TS(day, time),
                     submitted_by_patient=portal, verified_by=uid('nurse2') if verified else None,
                     verified_at=TS(day, '20:40') if verified else None, answers=answers))
insert('intake_forms', rows)

# ---- emergencies
w('-- ---------- 10) Emergency reports: 4 in three weeks, all closed, + 1 "not an emergency" answered by the doctor ----------')
rows = []
for e in EMERGENCIES:
    h, m = map(int, e['at'].split(':'))
    start = h * 60 + m

    def at(offset):
        return Raw(f"CAST({D(e['day']).sql} AS TIMESTAMP) + INTERVAL '{start + offset}' MINUTE") if offset is not None else None

    declined = e['status'] == 'DECLINED'
    rows.append(dict(type=e['type'], location=e['location'], description=e['desc'], phone=e.get('phone'),
                     reported_by=uid(e['by']), reporter_name=e['name'], reporter_role=e['role'],
                     reporter_patient_id=pid(e['patient']), status=e['status'],
                     doctor_advice=e.get('advice'), declined_by=DOCTOR if declined else None,
                     declined_at=at(e.get('declined')), created_at=at(0), acknowledged_at=at(e.get('ack')),
                     on_the_way_at=at(e.get('way')), completed_at=at(e.get('done')), last_updated_by=DOCTOR))
insert('emergency_alerts', rows)

w('-- ---------- 11) A guest who forgot the room password (waits for the hotel) ----------')
insert('password_reset_requests', [dict(user_id=uid('cb-310'), status='PENDING', requested_at=TS(0, '08:10'),
                                        resolved_by=None, resolved_at=None)])

os.makedirs(os.path.dirname(os.path.abspath(OUT)), exist_ok=True)
with open(OUT, 'w', encoding='utf-8', newline='\n') as f:
    f.write('\n'.join(out))
print(f'wrote {OUT}: {len(V)} visits, {sum(1 for v in V if v["fu"]) + len(BOOKINGS)} follow-ups, '
      f'{len(EMERGENCIES)} emergency reports, {sum(len(r[4]) for r in ROOMS)} people in stays')
