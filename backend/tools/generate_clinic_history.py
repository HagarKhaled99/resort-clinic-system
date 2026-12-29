"""Generates backend/src/main/resources/db/demo/V953__demo_clinic_history.sql (Dec 2026).

Adds about three months of ordinary clinic work BEFORE the three weeks of V906, so that the visit history, the monthly
statistics and the stock movements look like a clinic that has been running for a while. It only ADDS rows:

  * no emergency reports at all (user decision, 29 Dec 2026);
  * nothing that exists is changed or deleted, except that rows of this file dated today or later are taken out again;
  * a row whose medicine, account or case type is missing is skipped – the script never stops the start of the server.

Every person, phone number, passport and story is MADE UP. Real patient records may not be used. The medicines, doses,
tests and the way of working are realistic. Run from the backend folder:  python tools/generate_clinic_history.py

With --live it writes db/live-history/V954 instead, for the published demonstration site, which never loads db/demo:
three months up to yesterday, the guests who stay in the hotels now, and the medicines that this site does not have yet.
"""
import json
import os
import random
import re
import sys
import uuid
from collections import Counter, defaultdict
from datetime import date

LIVE = '--live' in sys.argv
R = random.Random(20261229)
DB = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'main', 'resources', 'db')
OUT = os.path.join(DB, 'live-history', 'V954__clinic_history_live.sql') if LIVE else os.path.join(DB, 'demo', 'V953__demo_clinic_history.sql')
SLOTS = ['09:00', '09:30', '10:00', '10:30', '18:00', '18:30', '19:00', '19:30']
HOTELS = {'SR': 'Sunrise Resort', 'CB': 'Coral Bay Hotel', 'DR': 'Desert Rose Hotel'}
FIRST, LAST = -78, -1          # days before the first visit of V906 (day 0 = that visit)
RECENT = (19, 38)              # after the last visit of V906; only the days before "today" stay in the database
TODAY = date(2026, 12, 29)
if LIVE:                       # day 0 = the day the file is loaded
    FIRST, RECENT = -90, (0, 0)

# ===================================================================== people
# nationality: weight, language, men, women, surnames (m, f), addresses, phone, passport
P = {
    'German': (25, 'de', 'Stefan Jürgen Tobias Florian Matthias Uwe Sebastian Jonas Holger Daniel Philipp Bernd', 'Sabine Katrin Monika Nadine Susanne Birgit Laura Miriam Petra Johanna Heike Franziska',
               'Hoffmann Schäfer Koch Richter Krüger Hartmann Lange Schmitz Krause Vogel Brandt Winkler Lorenz Seidel Kuhn Pohl'.split(), None,
               ['Gartenstraße 27, 50674 Köln', 'Lindenallee 14, 22767 Hamburg', 'Am Stadtpark 5, 90409 Nürnberg', 'Bahnhofstraße 61, 70372 Stuttgart', 'Goethestraße 19, 04109 Leipzig', 'Wiesenweg 3, 48149 Münster', 'Kaiserstraße 88, 76133 Karlsruhe', 'Rosenweg 12, 30171 Hannover', 'Schulstraße 9, 01099 Dresden', 'Ringstraße 40, 86159 Augsburg'], 'Germany'),
    'Russian': (17, 'ru', 'Sergei Andrei Mikhail Nikolai Pavel Roman Viktor Denis Oleg Maxim', 'Natalia Svetlana Tatiana Irina Yulia Anastasia Marina Ekaterina Galina Daria',
                'Kuznetsov Sokolov Popov Lebedev Kozlov Novikov Egorov Pavlov Semenov Golubev Vinogradov Fedorov'.split(), 'a',
                ['ul. Lenina 48, kv. 17, Yekaterinburg', 'Leninsky pr. 73, kv. 205, Moscow', 'ul. Gagarina 11, kv. 34, Samara', 'ul. Sovetskaya 6, kv. 9, Tula', 'Ligovsky pr. 50, kv. 88, St Petersburg', 'ul. Mira 25, kv. 61, Krasnodar', 'ul. Kirova 102, kv. 5, Novosibirsk'], 'Russia'),
    'Polish': (13, 'pl', 'Marek Krzysztof Paweł Michał Grzegorz Łukasz Adam Rafał', 'Magdalena Joanna Ewa Małgorzata Aleksandra Dorota Karolina Natalia',
               'Wiśniewski Wójcik Kamiński Lewandowski Zieliński Szymański Dąbrowski Kozłowski Jankowski'.split(), 'ska',
               ['ul. Mickiewicza 31/4, 60-836 Poznań', 'ul. Piotrkowska 112, 90-006 Łódź', 'ul. Puławska 45/12, 02-508 Warszawa', 'ul. Legnicka 17, 53-671 Wrocław', 'ul. Kościuszki 8, 40-049 Katowice', 'ul. Lipowa 22, 15-427 Białystok'], 'Poland'),
    'British': (13, 'en', 'Oliver Andrew Simon Peter Matthew Graham Callum Stephen', 'Sophie Charlotte Karen Rebecca Helen Lucy Amanda Rachel',
                'Harris Thompson Walker Robinson Hughes Edwards Green Baker Mitchell Turner Cooper'.split(), None,
                ['28 Park Avenue, Leeds LS8 2JH', '5 Church Street, Exeter EX2 5EE', '61 Victoria Road, Glasgow G42 7AA', '12 Orchard Close, Reading RG6 1BD', '40 Station Road, Cardiff CF14 5LT', '9 Queens Drive, Liverpool L15 7NE', '17 Elm Grove, Norwich NR3 3LG'], 'United Kingdom'),
    'Italian': (10, 'it', 'Andrea Luca Matteo Stefano Roberto Davide Giorgio', 'Elena Silvia Martina Valentina Laura Federica Paola',
                'Ferrari Esposito Romano Colombo Ricci Marino Greco Gallo Moretti'.split(), None,
                ['Via Roma 45, 37121 Verona', 'Via Dante 9, 40125 Bologna', 'Viale Europa 72, 00144 Roma', 'Via Mazzini 16, 50132 Firenze', 'Corso Italia 130, 95127 Catania', 'Via Manzoni 3, 35126 Padova'], 'Italy'),
    'Czech': (6, 'en', 'Petr Tomáš Jan Ondřej Martin', 'Jana Lucie Tereza Lenka Veronika', 'Novák Svoboda Dvořák Černý Procházka'.split(), 'cz',
              ['Husova 14, 370 01 České Budějovice', 'Masarykova 28, 602 00 Brno', 'Vinohradská 91, 120 00 Praha', 'Nádražní 5, 702 00 Ostrava'], 'Czech Republic'),
    'French': (5, 'en', 'Nicolas Laurent Antoine Mathieu', 'Camille Sandrine Céline Aurélie', 'Moreau Lefebvre Garnier Rousseau Fontaine'.split(), None,
               ['24 avenue Jean Jaurès, 31000 Toulouse', '7 rue Nationale, 59800 Lille', '33 rue Paradis, 13006 Marseille', '15 quai de la Fosse, 44000 Nantes'], 'France'),
    'Dutch': (3, 'en', 'Jeroen Bas Willem', 'Marieke Sanne Femke', 'van Dijk;de Vries;Bakker;Visser'.split(';'), None,
              ['Kerkstraat 18, 3581 RG Utrecht', 'Molenweg 7, 5611 KJ Eindhoven', 'Oude Gracht 52, 9712 AB Groningen'], 'Netherlands'),
    'Egyptian': (8, 'ar', 'Karim Tarek Hossam Sherif Amr Mostafa Khaled Wael Ramy Islam', 'Dina Mona Yasmin Noha Heba Rania Aya Marwa Nesma Shimaa',
                 'Ibrahim;Abdelrahman;Mansour;El-Sherbiny;Shalaby;Gamal;Ezzat;Saleh;Fouad;Nabil;Zaki;Helmy'.split(';'), None,
                 ['14 Abbas El-Akkad St, Nasr City, Cairo', '22 Fouad St, Alexandria', '6 Gameat El-Dewal St, Mohandessin, Giza', '9 El-Bahr St, Tanta', '31 El-Gomhoria St, Mansoura', '3 El-Nasr Rd, Assiut'], 'Egypt'),
}
CHILDREN = {'German': 'Finn Mia Paul Emilia', 'Russian': 'Artem Sofia Timofei Polina', 'Polish': 'Jakub Zofia Antoni Hanna', 'British': 'Harry Isla Alfie Poppy', 'Italian': 'Leonardo Alice Tommaso Greta',
            'Czech': 'Matyáš Eliška Vojtěch Anežka', 'French': 'Hugo Manon Théo Chloé', 'Dutch': 'Daan Lotte Sem Fenna', 'Egyptian': 'Adam Malak Yassin Jana'}
INSURER = {'German': 'ADAC Auslandskrankenschutz', 'Russian': 'Ингосстрах', 'Polish': 'PZU Wojażer', 'British': 'Aviva travel insurance', 'Italian': 'Europ Assistance', 'Czech': 'Kooperativa', 'French': 'Mondial Assistance', 'Dutch': 'ANWB', 'Egyptian': None}
JOBS = ['kitchen', 'housekeeping', 'garden', 'animation team', 'reception', 'maintenance', 'restaurant', 'pool']
used_names = {'Anna Müller', 'Lena Müller', 'Hans Becker', 'Marco Bianchi', 'Emily Clarke', 'Giulia Rossi', 'Sara Hassan', 'Mahmoud Fathy', 'Youssef Adel'}
used_pass = set()


def surname(nat, base, female):
    rule = P[nat][5]
    if not female or not rule:
        return base
    if rule == 'a':
        return base + 'a'
    if rule == 'ska':
        return base[:-1] + 'a' if base.endswith('ski') else base
    return {'Novák': 'Nováková', 'Svoboda': 'Svobodová', 'Dvořák': 'Dvořáková', 'Černý': 'Černá', 'Procházka': 'Procházková'}[base]


def digits(n):
    return ''.join(R.choice('0123456789') for _ in range(n))


def phone(nat):
    # ranges reserved for invented numbers where the country has one (Germany, UK, France)
    return {'German': lambda: '+49 1713920' + digits(3), 'British': lambda: '+44 7700900' + digits(3), 'French': lambda: '+33 639980' + digits(3),
            'Russian': lambda: '+7 9' + digits(9), 'Polish': lambda: '+48 ' + R.choice('5678') + digits(8), 'Italian': lambda: '+39 3' + digits(9), 'Czech': lambda: '+420 7' + digits(8),
            'Dutch': lambda: '+31 6' + digits(8), 'Egyptian': lambda: '+20 1' + R.choice('0125') + digits(8)}[nat]()


def passport(nat, dob, female):
    while True:
        n = {'German': lambda: 'C' + ''.join(R.choice('CFGHJKLMNPRTVWXYZ0123456789') for _ in range(8)), 'British': lambda: '5' + digits(8), 'French': lambda: '2' + R.choice('0123') + 'F' + R.choice('ABCDEFHKV') + digits(5),
             'Russian': lambda: '7' + digits(8), 'Polish': lambda: 'E' + R.choice('ABCEFGHJ') + digits(7), 'Italian': lambda: 'Y' + R.choice('ABC') + digits(7), 'Czech': lambda: '4' + digits(7),
             'Dutch': lambda: 'N' + R.choice('PRSTUVW') + ''.join(R.choice('BCDFGHJKLMNPRSTVWXYZ0123456789') for _ in range(6)) + R.choice('0123456789'),
             # Egyptian national ID: century, birth date, governorate, serial (odd = male), check digit
             'Egyptian': lambda: ('3' if dob.year >= 2000 else '2') + dob.strftime('%y%m%d') + R.choice(['01', '02', '21', '16', '12', '25', '31']) + digits(3) + R.choice('2468' if female else '13579') + digits(1)}[nat]()
        if n not in used_pass:
            used_pass.add(n)
            return n


def person(nat, female, age, last=None):
    child = age < 16
    pool = (CHILDREN[nat].split()[1 if female else 0::2] if child else P[nat][3 if female else 2].split())
    for _ in range(500):
        base = last or R.choice(P[nat][4])
        name = f'{R.choice(pool)} {surname(nat, base, female)}'
        if name not in used_names:
            break
        if last and child:
            pool = pool + (['Lina', 'Nora', 'Ida'] if female else ['Leo', 'Max', 'Oskar'])
    used_names.add(name)
    dob = date(TODAY.year - age, R.randint(1, 9), R.randint(1, 28))
    return dict(name=name, base=base, dob=dob, sex='FEMALE' if female else 'MALE', nat=nat, lang=P[nat][1], age=age, child=child, passport=passport(nat, dob, female),
                phone=None if child else phone(nat), allergies=None, chronic=None, meds=None)


# ===================================================================== medical stories
# tag 'nsaid' / 'antibiotic': never for a patient with a fitting allergy, a blood thinner or a chronic disease
def S(cls, w, dx, c, h, e, i, t=(), rx=(), v=None, who='adult', fu=None, tags=(), inv=(), suspected=False, chronic=None):
    return dict(cls=cls, w=w, dx=dx, c=c, h=h, e=e, i=i, t=t, rx=rx, v=v or {}, who=who, fu=fu, tags=tags, inv=inv, suspected=suspected, chronic=chronic)


PARA = ('Paracetamol 500mg', 10, '1 g', 'every 6 hours when needed', 3)
IBU = ('Ibuprofen 400mg', 9, '400 mg', 'every 8 hours with food', 3)
ORS = ('Oral rehydration salts', 6, '1 sachet in 200 ml water', 'after each loose stool', 2)
LOP = ('Loperamide 2mg', 6, '2 tablets first, then 1', 'after each loose stool, max 8 a day', 2)
HYO = ('Hyoscine butylbromide 10mg', 9, '1 tablet', '3 times a day', 3)
CET = ('Cetirizine 10mg', 5, '10 mg', 'once a day in the evening', 5)
HYC = ('Hydrocortisone 1% cream', 1, 'thin layer', 'twice a day', 5)
FUS = ('Fusidic acid 2% cream', 1, 'thin layer', '3 times a day', 7)
DGE = ('Diclofenac 1% gel', 1, 'thin layer', '3 times a day', 5)
OFL = ('Ofloxacin 0.3% ear drops', 1, '10 drops', 'once a day', 7)
CHL = ('Chloramphenicol 0.5% eye drops', 1, '1 drop', 'every 4 hours by day', 5)
DIM = ('Dimenhydrinate 50mg', 6, '50 mg', '30 minutes before the trip, then every 8 hours', 2)
OME = ('Omeprazole 20mg', 14, '20 mg', 'once a day before breakfast', 14)
MET = ('Metoclopramide 10mg', 6, '10 mg', 'up to 3 times a day before meals', 2)

STORIES = [
    S('Gastrointestinal', 15, "Traveller's diarrhoea",
      ['Loose stools since {since}, {n} times today, cramps before each one', 'Watery diarrhoea {n} times since {since}, no appetite', 'Upset stomach since {since}: cramps and {n} watery stools', 'Diarrhoea and a bloated stomach since {since}'],
      ['Ate salad and ice cream at the buffet. No blood in the stool.', 'Day trip to town the day before, drank fruit juice with ice. No blood in the stool.', 'Partner had the same two days ago and is fine again. No fever at home.', 'Brushes teeth with tap water. No blood, no vomiting.'],
      ['Tongue slightly dry, abdomen soft, no guarding, loud bowel sounds.', 'Well hydrated, abdomen soft, mild tenderness around the navel.', 'Not in distress. Abdomen soft, not tender in the right lower part. Skin turgor normal.'],
      ['Drink at least 3 litres a day; rice, bananas, toast. Come back if there is blood, fever above 38.5 or no better in 2 days.', 'Small sips often, no milk or alcohol. Come back at once with blood in the stool or high fever.'],
      t=['Oral rehydration, tablets for the cramps.', 'Oral rehydration; loperamide only for the bus trip.'], rx=[(ORS, HYO), (ORS, LOP), (ORS,), (ORS, LOP, HYO)], v=dict(t=(36.6, 37.7), p=(74, 98)),
      fu=(.28, 2, 'Check the diarrhoea and drinking', "Diarrhoea has stopped, still a little tired", "Traveller's diarrhoea – recovered", 'Tongue moist, abdomen soft and not tender.', 'Normal food again; bottled water only.')),
    S('Gastrointestinal', 6, 'Acute gastroenteritis', ['Vomited {n} times since {since}, cannot keep food down', 'Nausea and vomiting since {since}, then diarrhoea'], ['No blood. Passed urine this morning.', 'Two other people at the same table were sick too.'],
      ['Pale, tongue dry, abdomen soft. No neck stiffness.', 'Abdomen soft, mild tenderness in the upper part. Pulse regular.'], ['A few sips every 5 minutes. Come back today if nothing stays down.', 'No solid food until the evening, then soup and toast.'],
      t=['Metoclopramide and oral rehydration; kept down 300 ml in the clinic.'], rx=[(MET, ORS)], v=dict(t=(36.9, 38.1), p=(84, 104)),
      fu=(.45, 1, 'Check drinking after the vomiting', 'No vomiting since last evening, ate some rice', 'Acute gastroenteritis – getting better', 'Tongue moist, pulse normal, abdomen soft.', 'Eat small meals; no trip in the heat tomorrow.')),
    S('Gastrointestinal', 4, 'Gastritis / heartburn', ['Burning pain in the upper stomach after meals for {n} days', 'Heartburn at night since arriving, worse after dinner'], ['More coffee and wine than at home. No black stool, no weight loss.', 'Took ibuprofen for back pain last week. No black stool.'],
      ['Mild tenderness in the upper abdomen, no guarding.'], ['No alcohol, coffee or late meals; no ibuprofen. See the family doctor if it lasts longer than 2 weeks.'], rx=[(OME,)]),
    S('Gastrointestinal', 2, 'Constipation', ['No bowel movement for {n} days, feels bloated'], ['Long flight, drinks little, other food than at home. Passing wind.'], ['Abdomen soft, slightly bloated, not tender.'], ['Drink 2–3 litres, fruit and a walk every day. Come back with vomiting or strong pain.'], t=['Advice on drinking and food; no medicine needed.']),
    S('Respiratory', 9, 'Common cold (viral upper respiratory infection)', ['Blocked nose, sneezing and a sore throat for {n} days', 'Runny nose and dry cough since the flight', 'Cough and hoarse voice for {n} days, the air conditioning makes it worse'], ['No fever, no shortness of breath.', 'A child in the family had a cold before the trip.'],
      ['Throat a little red, no white spots. Lungs clear.', 'Nose blocked, ears normal, lungs clear, neck soft.'], ['Warm drinks, air conditioning on 24 °C. Antibiotics are not needed. No diving until the nose is free.', 'Rest and drink enough; come back if fever or short of breath.'], rx=[(PARA,)], v=dict(t=(36.5, 37.5))),
    S('Respiratory', 5, 'Viral pharyngitis', ['Sore throat for {n} days, painful to swallow', 'Sore throat and tired since {since}'], ['Has a cough. No contact with a sick person known.'], ['Throat red, tonsils without white spots, no swollen neck nodes. Lungs clear.'], ['Warm or cold drinks as it feels better; antibiotics are not needed. Come back if the fever goes above 38.5.'],
      rx=[(PARA,), (IBU,)], tags=('nsaid',), v=dict(t=(36.9, 37.9))),
    S('Respiratory', 3, 'Streptococcal pharyngitis', ['Very sore throat and fever since {since}, cannot eat solid food'], ['No cough, no runny nose.'], ['Tonsils swollen with white spots, tender neck nodes, no rash. Rapid strep A test positive.'], ['Take all tablets even when it feels better. Drink enough; come back if swallowing or breathing becomes difficult.'],
      t=['Azithromycin because the clinic had no plain penicillin.'], rx=[(('Azithromycin 500mg', 3, '500 mg', 'once a day', 3), PARA)], v=dict(t=(38.2, 39.0), p=(92, 108)), tags=('antibiotic',), inv=[('Rapid strep A test', 'LAB_OTHER')],
      fu=(.7, 2, 'Check the throat', 'Throat much better, no fever since yesterday', 'Streptococcal pharyngitis – getting better', 'Tonsils less swollen, no fever.', 'Finish the tablets.')),
    S('Respiratory', 3, 'Acute sinusitis', ['Pressure over the cheeks and blocked nose for {n} days, worse when bending down'], ['Cold before the trip, then a flight and one dive.'], ['Tender over the right cheek, nose blocked, no fever, eyes normal.'], ['Salt-water nose rinse twice a day. No diving or flying lessons until it is gone. Come back with fever or swelling around the eye.'], rx=[(PARA,)]),
    S('Respiratory', 4, 'Asthma, mild attack', ['Wheezing at night since {since}, needs the inhaler more often', 'Tight chest and cough after running on the beach'], ['Known asthma, brought only one inhaler. Never in hospital for it.'], ['Soft wheeze on both sides, speaks in full sentences.'], ['Keep the inhaler with you; avoid smoke and the dusty quad tour. Come at once if it does not help.'],
      t=['4 puffs of salbutamol with a spacer, better after 15 minutes.'], rx=[(('Salbutamol 100mcg inhaler', 1, '2 puffs', 'every 4–6 hours when needed', 14),)], v=dict(p=(86, 104), r=(18, 22), s=(95, 97)), chronic=('Asthma', 'Salbutamol inhaler when needed'),
      fu=(.6, 2, 'Listen to the lungs again', 'Slept well, used the inhaler once', 'Asthma – stable', 'Lungs clear, no wheeze.', 'Continue as at home; carry the inhaler.')),
    S('Injury / Trauma', 6, 'Sprained {side} ankle', ['Twisted the {side} ankle on the pool steps {ago}', 'Stepped into a hole on the beach {ago}, {side} ankle swollen', 'Turned the {side} foot getting off the boat {ago}'], ['Could walk right after it. No earlier injury.'], ['Swelling over the outer {side} ankle, can take 4 steps, no pain on the bone.', 'Bruise and swelling below the outer ankle, no pain on the bone, foot warm.'],
      ['Ice 20 minutes 3 times a day, keep the foot up, bandage by day. Start to walk normally after 2–3 days.'], t=['Elastic bandage, ice.'], rx=[(IBU, DGE), (DGE,), (IBU,)], tags=('nsaid',),
      fu=(.35, 3, 'Check the ankle', '{side} ankle less swollen, walks without a stick', 'Sprained ankle – getting better', 'Little swelling, stable, walks normally.', 'Bandage for the flight; exercises as shown.')),
    S('Injury / Trauma', 5, 'Sea urchin spines in the {side} foot', ['Stepped on a sea urchin {ago}, spines in the {side} foot', 'Sea urchin injury of the {side} heel {ago}, hurts when walking'], ['Entered the water without shoes. Tetanus vaccine within the last 10 years.'], ['About {n} dark spines in the sole, no redness, toes move normally.'], ['Warm foot baths twice a day, reef shoes in the water. Come back if it gets red, hot or swollen.'],
      t=['Hot water 45 °C for 30 minutes, visible spines removed, wound cleaned.'], rx=[(FUS, PARA), (FUS,)],
      fu=(.5, 2, 'Look for spines that are left', 'Foot better, one spot still sore', 'Sea urchin injury – healing', 'One small spine removed, no infection.', 'Dry dressing for two days.')),
    S('Injury / Trauma', 5, 'Coral cut on the {side} leg', ['Scraped the {side} shin on coral {ago}', 'Cut from coral on the {side} knee {ago}, still oozing'], ['Snorkelling from the shore. Tetanus vaccine is up to date.'], ['Several shallow cuts, no coral pieces left, skin around it slightly red.'], ['Keep it dry for 3 days, clean dressing every day. Come back if the redness spreads or with fever.'],
      t=['Rinsed with saline for 10 minutes, coral dust removed, dressing.'], rx=[(FUS,)], fu=(.6, 2, 'Change the dressing', 'Dressing change, no more oozing', 'Coral cut – healing well', 'Clean wound, redness gone.', 'No dressing needed after tomorrow.')),
    S('Injury / Trauma', 3, 'Cut on the {side} hand', ['Cut the {side} hand with a kitchen knife {ago}', 'Cut on the {side} palm from broken glass {ago}'], ['Bleeding stopped with pressure. Tetanus vaccine given in 2022.'], ['2 cm clean cut, fingers move and feel normally, no glass seen.'], ['Keep dry; no work in water. Stitches out after 8–10 days.'], t=['Cleaned, 3 stitches, dressing.'], rx=[(PARA,)], who='staff',
      fu=(1, 9, 'Take out the stitches', 'Stitch removal, {side} hand', 'Cut on the hand – healed', 'Wound closed, 3 stitches removed.', 'Can work normally again.')),
    S('Injury / Trauma', 3, 'Low back strain', ['Low back pain since lifting {thing} {ago}'], ['No pain down the leg, no numbness, no problem passing urine.'], ['Tight muscles on both sides, bends with pain, reflexes and strength normal.'], ['Keep moving, no heavy lifting for a week. Come at once with numbness or weakness in the legs.'], rx=[(IBU, DGE)], tags=('nsaid',), who='staff',
      fu=(.4, 4, 'Check the back', 'Back pain much less, slept well', 'Low back strain – getting better', 'Bends freely, walks normally.', 'Lift with bent knees; light work until the weekend.')),
    S('Injury / Trauma', 2, 'Bruised {side} wrist', ['Fell on the {side} hand playing beach volleyball {ago}'], ['Pain when holding a glass.'], ['Slight swelling, no pain on the bone at the base of the thumb, full movement with pain.'], ['Rest and ice; X-ray at the hospital if it is not better in 3 days.'], t=['Elastic bandage.'], rx=[(DGE, PARA)], tags=('nsaid',), inv=[('X-ray wrist', 'XRAY')]),
    S('Skin & Allergy', 6, 'Jellyfish sting on the {side} arm', ['Jellyfish touched the {side} arm {ago}, red burning lines', 'Red itchy stripes on the {side} forearm after swimming {ago}'], ['No trouble breathing, no earlier allergic reaction.'], ['Red raised lines on the forearm, no blisters. Breathing and voice normal.'], ['Do not scratch; wear a rash shirt in the water. Come at once with swelling of the face or trouble breathing.'],
      t=['Rinsed with sea water, tentacles removed with a card, warm pack.'], rx=[(HYC, CET), (HYC,)]),
    S('Skin & Allergy', 6, 'Infected insect bites', ['Itchy bites on both legs for {n} days, two of them now sore', 'Mosquito bites on the ankles, one is red and swollen'], ['Scratched them at night. No fever.'], ['Several small bites; two with a red edge of about 2 cm, no pus, no red line.'], ['Repellent in the evening, long trousers. Come back if the redness grows or with fever.'], rx=[(FUS, CET), (HYC, CET)]),
    S('Skin & Allergy', 4, 'Prickly heat (sweat rash)', ['Itchy small red spots on the back and chest for {n} days'], ['First days in the heat, uses a thick sun cream.'], ['Many tiny red spots on the back, no blisters, no fever.'], ['Cool showers, loose cotton clothes, light lotion instead of cream.'], rx=[(CET,), (HYC,)]),
    S('Skin & Allergy', 4, 'Hives, cause not known', ['Itchy raised patches on the arms and stomach since {since}'], ['Ate shrimps for the first time; no new medicine.', 'New sun cream since two days; no new food or medicine.'], ['Raised red patches on the arms and trunk. Lips and tongue normal, lungs clear.'], ['Avoid shrimps and the new cream. Call the doctor at once with swollen lips or trouble breathing.'],
      t=['Observed for one hour, no swelling of the face.'], rx=[(CET,)], fu=(.4, 1, 'Check the skin', 'Rash almost gone, no itching last night', 'Hives – settled', 'No new patches, breathing normal.', 'Allergy test at home if it comes back.')),
    S('Skin & Allergy', 2, "Athlete's foot", ['Itching and cracked skin between the toes for {n} days'], ['Wears closed shoes at work.'], ['White, peeling skin between the 4th and 5th toe, no pus.'], ['Dry well between the toes, change socks every day, own towel. Antifungal cream from the pharmacy for 2 weeks.'], who='staff'),
    S('Heat-related', 7, 'Sunburn', ['Painful red shoulders and back after {n} hours on the beach', 'Sunburn on the legs and stomach since {since}, cannot sleep', 'Red burning skin after the boat trip {ago}'], ['Used sun cream only once. No headache, no vomiting.', 'Fell asleep in the sun. Drank enough.'], ['Red, warm, painful skin, no blisters. Drinks well.', 'Even redness on the shoulders, two tiny closed blisters.'],
      ['No sun for 3 days, cotton shirt, drink 2–3 litres. Do not open blisters.'], t=['Cool wet cloths, light lotion.'], rx=[(PARA,), (IBU,), (HYC, PARA)], tags=('nsaid',), v=dict(t=(36.8, 37.5))),
    S('Heat-related', 4, 'Heat exhaustion', ['Dizzy and weak after the desert tour {ago}', 'Headache and nausea after working outside since the morning', 'Felt faint at the pool bar at noon'], ['Drank less than one litre during the day.', 'No fainting, no chest pain, no confusion.'], ['Alert, skin moist, tongue dry. Better after 30 minutes lying down.'], ['Drink 3 litres with some salty food; stay in the shade from 11:00 to 16:00.'],
      t=['Cool room, legs up, oral rehydration 1 litre in 90 minutes.'], rx=[(ORS,)], v=dict(t=(37.3, 38.1), p=(92, 110), low=True), fu=(.3, 1, 'Check blood pressure and drinking', 'Feels well again, drank enough', 'Heat exhaustion – recovered', 'Blood pressure normal, tongue moist.', 'Short trips only in the early morning.')),
    S('Cardiac', 4, 'High blood pressure without the usual tablets', ['Ran out of blood pressure tablets {n} days ago', 'Blood pressure high at the hotel gym; tablets are in the lost suitcase'], ['Takes amlodipine 5 mg at home. No chest pain, no vision problems.'], ['Heart sounds normal, lungs clear, no swollen legs.'], ['One tablet every morning, less salt. Come at once with chest pain, weakness or a very strong headache.'],
      t=['Amlodipine restarted.'], rx=[(('Amlodipine 5mg', 7, '5 mg', 'once a day in the morning', 7),)], v=dict(high=True), who='older', chronic=('High blood pressure', 'Amlodipine 5 mg once a day'),
      fu=(.85, 3, 'Blood pressure check', 'Blood pressure check, takes the tablet every morning', 'High blood pressure – controlled', 'No complaints, heart and lungs normal.', 'Continue the tablet; show the values to the family doctor.')),
    S('Cardiac', 2, 'Palpitations, no heart rhythm problem found', ['Heart beating fast for some minutes twice since {since}'], ['Four coffees a day and little sleep. No chest pain, did not faint.'], ['Pulse regular. ECG normal, no signs of poor blood flow.'], ['Less coffee and energy drinks. Come at once with chest pain or fainting.'], inv=[('ECG', 'OTHER')], t=['Explained the normal ECG.']),
    S('Other', 7, "Swimmer's ear, {side}", ['Pain in the {side} ear for {n} days, worse when touching it', '{side} ear itchy and blocked since {since}'], ['Swims and snorkels every day.'], ['Pain when the outer ear is pulled. Ear canal red and swollen, eardrum normal.'], ['Keep the ear dry for a week: no diving, cotton wool with cream in the shower.'], rx=[(OFL, PARA), (OFL,)], inv=[('Otoscopy', 'OTHER')], tags=('antibiotic',),
      fu=(.5, 3, 'Check the ear', '{side} ear no longer painful', "Swimmer's ear – getting better", 'Ear canal less swollen, eardrum normal.', 'Finish the drops; dry the ears after swimming.')),
    S('Other', 4, 'Conjunctivitis', ['Red sticky {side} eye since {since}', 'Both eyes red and gritty after the pool for {n} days'], ['No contact lenses. Sees normally.'], ['Red eye with some discharge, clear cornea, normal vision, no pain with light.'], ['Wash hands often, own towel, no pool for 3 days. Come at once with pain or poor vision.'], rx=[(CHL,)], tags=('antibiotic',)),
    S('Other', 4, 'Seasickness, advice before a boat trip', ['Vomited on the last boat trip, has a full-day trip tomorrow', 'Asks for something against seasickness before the diving safari'], ['No other illness, not driving.'], ['Normal examination.'], ['Take the tablet with food, sit in the middle of the boat, no alcohol. It makes sleepy: no driving, no diving.'], rx=[(DIM,)]),
    S('Other', 3, 'Tension headache', ['Headache like a tight band for {n} days'], ['Sleeps badly because of the time change. No vomiting, no vision problems, no injury.'], ['Neck muscles tight, no stiff neck, nerves normal.'], ['Drink enough, regular sleep, sunglasses. Come at once if it is sudden and very strong.'], rx=[(PARA,)]),
    S('Other', 3, 'Lower urinary tract infection', ['Burning when passing urine since {since}, has to go often'], ['No fever, no back pain. Not pregnant.'], ['Loins not tender, mild pain above the bladder. Urine dipstick: leucocytes ++, nitrite positive.'], ['Drink 2–3 litres. Come back with fever, back pain or no better in 2 days.'], rx=[(('Amoxicillin/clavulanic acid 625mg', 15, '625 mg', '3 times a day with food', 5),)], who='female', tags=('antibiotic',), inv=[('Urinalysis', 'LAB_URINE')],
      fu=(.5, 3, 'Check the symptoms and the urine', 'No more burning', 'Urinary tract infection – settled', 'Dipstick normal, no fever.', 'Finish the tablets.')),
    # ---- children (a parent is with them)
    S('Gastrointestinal', 6, 'Acute gastroenteritis, not dehydrated', ['Vomited {n} times since {since}, then loose stools', 'Diarrhoea since {since}, drinks but does not eat'], ['Plays a little. Passed urine 3 hours ago.'], ['Alert, moist tongue, cries with tears, abdomen soft.'], ['Small sips of the rehydration drink every few minutes. Come at once if very sleepy or no urine for 6 hours.'], rx=[(ORS,)], v=dict(t=(36.9, 38.3)), who='child',
      fu=(.5, 1, 'Check drinking', 'No vomiting since the morning, drinks well', 'Acute gastroenteritis – getting better', 'Playing in the waiting room, tongue moist.', 'Normal food again step by step.')),
    S('Other', 5, "Swimmer's ear, {side}", ['Pain in the {side} ear since {since}, cried at night'], ['Dives in the pool the whole day.'], ['Pain when the ear is pulled, ear canal red, eardrum normal. No fever.'], ['No water in the ear for a week.'], rx=[(OFL, 'SYRUP'), (OFL,)], who='child', inv=[('Otoscopy', 'OTHER')], tags=('antibiotic',)),
    S('Respiratory', 5, 'Viral upper respiratory infection with fever', ['Fever and runny nose since {since}', 'Cough and fever for {n} days, sleeps badly'], ['Drinks well. All vaccines given.'], ['Throat red, ears normal, lungs clear, neck soft, no rash.'], ['Light clothes, drinks, rest. Come back if the fever lasts more than 3 days or the child is very sleepy.'], rx=[('SYRUP',)], v=dict(t=(38.0, 38.9)), who='child'),
    S('Skin & Allergy', 3, 'Insect bites', ['Many itchy bites on the arms and legs since {since}'], ['Played on the grass in the evening. No allergy known.'], ['About {n} small red bites, no infection. Breathing normal.'], ['Repellent for children and long sleeves in the evening; keep the nails short.'], rx=[(HYC,)], who='child'),
    S('Injury / Trauma', 3, 'Small cut on the {side} knee', ['Fell next to the pool {ago}, {side} knee bleeding'], ['Did not hit the head. Vaccines complete.'], ['1 cm shallow cut, clean, moves the knee normally.'], ['Keep dry for 2 days; new plaster every day.'], t=['Cleaned, skin strips.'], who='child'),
]
ALLERGY = [('Penicillin (rash)', 'antibiotic'), ('Ibuprofen (wheezing)', 'nsaid'), ('Aspirin (hives)', 'nsaid'), ('Sulfa drugs (rash)', None), ('Shellfish', None), ('Bee venom', None), ('Peanuts', None), ('Codeine (nausea)', None)]
CHRONIC = [('High blood pressure', 'Ramipril 5 mg once a day'), ('High blood pressure', 'Bisoprolol 2.5 mg once a day'), ('Hypothyroidism', 'Levothyroxine 75 mcg once a day'), ('Diabetes type 2', 'Metformin 500 mg twice a day'), ('High cholesterol', 'Atorvastatin 20 mg in the evening'), ('Migraine', 'Sumatriptan 50 mg when needed'), ('Reflux disease', 'Pantoprazole 20 mg once a day')]


def fill(t, k):
    t = t.format(**k)
    return t[0].upper() + t[1:]


def vitals(s, p, recovered=False):
    v = {} if recovered else s['v']
    u = R.uniform
    kg = round(R.gauss(70 if p['sex'] == 'FEMALE' else 84, 9), 1) if not p['child'] else round(8 + 2.6 * p['age'] + u(-1.5, 2), 1)
    kg = p.setdefault('kg', max(kg, 9))
    t = round(u(*v.get('t', (36.4, 37.1))), 1)
    if p['child']:
        return t, None, None, R.randint(86, 118), R.randint(20, 26), R.randint(97, 99), kg
    base = 112 + (p['age'] - 22) * .5
    sy, di = int(base + u(-7, 9)), int(70 + (p['age'] - 22) * .2 + u(-5, 7))
    if v.get('high'):
        sy, di = R.randint(158, 174), R.randint(94, 102)
    if v.get('low'):
        sy, di = R.randint(98, 108), R.randint(60, 68)
    return t, sy, di, R.randint(*v.get('p', (64, 86))), R.randint(*v.get('r', (13, 17))), R.randint(*v.get('s', (97, 99))), kg


# ===================================================================== build the visits
taken, per_day, rooms = set(), Counter(), defaultdict(list)
visits, patients, stays, follow_ups, intakes = [], [], [], [], []
last_story = []


def free_slot(day, preferred=None):
    if per_day[day] >= 4:
        return None
    free = [s for s in SLOTS if (day, s) not in taken]
    return R.choice(free) if free else None


def book(day, slot):
    taken.add((day, slot))
    per_day[day] += 1


def find_room(arr, dep):
    for _ in range(400):
        h = R.choices(['SR', 'CB', 'DR'], [5, 4, 3])[0]
        room = f'{h}-{R.randint(1, 4)}{R.randint(40, 68)}'  # rooms that V906 does not use
        if all(dep <= a or arr >= d for a, d in rooms[room]):
            rooms[room].append((arr, dep))
            return room
    raise SystemExit('no free room')


def stay(p, room, arr, dep, main, guardian=None):
    p['ref'] = str(uuid.UUID(int=R.getrandbits(128), version=4))
    stays.append(dict(p=p, room=room, arr=arr, dep=dep, main=main, guardian=guardian))


def add_visit(p, day, slot, story, fu_of=None):
    k = story['k']
    n = len(visits) + 1
    visits.append(dict(key=f'history-{n:04d}', p=p, day=day, slot=slot, story=story, k=k, fu_of=fu_of))
    return visits[-1]


def new_patient(day, slot, recent):
    global last_story
    pool = [s for s in STORIES if s['dx'] not in last_story]
    story = R.choices(pool, [s['w'] for s in pool])[0]
    last_story = (last_story + [story['dx']])[-3:]
    who = story['who']
    kind = 'STAFF' if who == 'staff' or (who == 'adult' and R.random() < .1) else 'NON_GUEST' if recent or R.random() < .05 else 'GUEST'
    if recent and who == 'child':
        kind = 'NON_GUEST'
    nat = 'Egyptian' if kind == 'STAFF' else R.choices(list(P), [P[x][0] for x in P])[0]
    female = who == 'female' or R.random() < .5
    if story['cls'] == 'Injury / Trauma' and who == 'staff':
        female = R.random() < .25
    age = R.randint(3, 12) if who == 'child' else R.randint(48, 74) if who == 'older' else R.randint(21, 46) if kind == 'STAFF' else R.choice([R.randint(22, 45), R.randint(28, 66), R.randint(35, 72)])
    p = person(nat, female, age)
    p.update(kind=kind, created=day)
    if story['chronic']:
        p['chronic'], p['meds'] = story['chronic']
    elif not p['child']:
        if not story['tags'] and age > 42 and R.random() < .38:
            p['chronic'], p['meds'] = R.choice(CHRONIC)
        if R.random() < .14:
            ok = [a for a, tag in ALLERGY if tag is None or tag not in story['tags']]
            p['allergies'] = R.choice(ok)
    elif R.random() < .1:
        p['allergies'] = R.choice(['Peanuts', 'Egg (rash)'])
    p['allergy_status'] = 'DOCUMENTED' if p['allergies'] else 'NO_KNOWN_ALLERGIES'
    if story['c'][0].startswith('Ran out'):
        p['meds'] += ' (ran out)'
    if kind == 'STAFF':
        block = R.choice('ABC')
        room = str(R.randint(1, 3)) + f'{R.randint(1, 24):02d}'
        p.update(place='Staff housing', room=room, address=f'Staff housing, block {block}, room {room}', arr=None, dep=None)
    elif kind == 'NON_GUEST':
        place = R.choice(['Marina Apartments', 'Blue Lagoon Camp', 'Safari boat'])
        p.update(place=place, room=None, address=f"{R.choice(P[nat][6])}, {P[nat][7]}", arr=day - R.randint(1, 5), dep=day + R.randint(2, 7))
    else:
        arr = day - R.choice([1, 1, 2, 2, 3, 3, 4, 5, 6])
        dep = arr + R.choice([7, 7, 7, 10, 10, 11, 14, 14])
        dep = max(dep, day + 1)
        room = find_room(arr, dep)
        p.update(place=HOTELS[room[:2]], room=room[3:], address=f"{R.choice(P[nat][6])}, {P[nat][7]}", arr=arr, dep=dep)
        parent = None
        if p['child']:
            pf = R.random() < .6
            parent = person(nat, pf, age + R.randint(26, 36), p['base'])
            parent['address'] = p['address']
            stay(parent, room, arr, dep, True)
        stay(p, room, arr, dep, parent is None, parent)
        if parent or R.random() < .6:
            other = person(nat, not (parent['sex'] == 'FEMALE') if parent else not female, max(21, (parent or p)['age'] + R.randint(-5, 5)), p['base'])
            other['address'] = p['address']
            stay(other, room, arr, dep, False)
        p['parent_phone'] = parent and parent['phone']
    if p['child'] and kind != 'GUEST':
        p['parent_phone'] = phone(nat)
    patients.append(p)
    n = R.randint(2, 5)
    k = dict(side=R.choice(['right', 'left']), n=n, since=R.choice(['yesterday', 'last night', 'this morning', 'yesterday evening', 'two days ago']), ago=R.choice(['yesterday', 'this morning', 'yesterday afternoon', 'two hours ago' if slot > '10' else 'yesterday evening']),
             thing=R.choice(['a full laundry bag', 'crates in the store', 'a mattress', 'luggage']))
    story = dict(story, k=k)
    v = add_visit(p, day, slot, story)
    v.update(c=fill(R.choice(story['c']), k), h=fill(R.choice(story['h']), k), e=fill(R.choice(story['e']), k), dx=fill(story['dx'], k), i=[x.strip() for x in [fill(R.choice(story['i']), k)]], t=[fill(R.choice(story['t']), k)] if story['t'] else [], vit=vitals(story, p),
             inv=story['inv'], rx=[])
    if kind == 'STAFF' and R.random() < .6:
        v['h'] = f"Works in {'the ' if True else ''}{R.choice(JOBS)}. " + v['h']
    if story['rx']:
        for m in R.choice(story['rx']):
            if m == 'SYRUP':
                m = ('Paracetamol syrup 120mg/5ml', 1, f'{round(p["kg"] * 15 / 24 * 2) / 2:g} ml', 'every 6 hours when needed', 3)
            v['rx'].append(m)
    if not recent and R.random() < .5:
        intakes.append(v)
    return v


for day in list(range(FIRST, LAST + 1)) + list(range(*RECENT)):
    recent = day > 0
    for _ in range(R.choices([0, 1, 2, 3], [10, 44, 34, 12])[0]):
        slot = free_slot(day)
        if not slot:
            continue
        book(day, slot)
        v = new_patient(day, slot, recent)
        # a third of the visits came from a booking in the portal
        if not recent and v['p']['kind'] == 'GUEST' and R.random() < .33:
            follow_ups.append(dict(p=v['p'], day=day, slot=slot, reason=v['c'][:200], status='COMPLETED', source='PATIENT_BOOKING', made=(day - 1, R.choice(['12:20', '15:45', '20:35', '21:10'])), by=None, visit=v))
        s = v['story']
        if not s['fu'] or recent or R.random() > s['fu'][0]:
            continue
        _, plus, reason, c2, dx2, e2, i2 = s['fu']
        when = day + plus
        planned = LIVE and 1 <= when <= 7
        if (when > LAST and not planned) or (v['p']['dep'] is not None and when >= v['p']['dep']):
            continue
        slot2 = free_slot(when)
        if not slot2:
            continue
        status = 'UPCOMING' if planned else R.choices(['COMPLETED', 'MISSED', 'CANCELLED'], [84, 9, 7])[0]
        fu = dict(p=v['p'], day=when, slot=slot2, reason=reason, status=status, source='ENCOUNTER', made=(day, slot), by=v, visit=None)
        follow_ups.append(fu)
        if status == 'COMPLETED':
            book(when, slot2)
            v2 = add_visit(v['p'], when, slot2, s)
            v2.update(c=fill(c2, s['k']), h=None, e=fill(e2, s['k']), dx=dx2, i=[i2], t=[], vit=vitals(s, v['p'], True), inv=[], rx=[])
            fu['visit'] = v2
        else:
            taken.add((when, slot2))

if LIVE:  # the next days are not empty either: check-ups of guests who are still in the hotel
    for v in [v for v in visits if v['day'] >= -13 and v['h'] and v['p']['dep'] is not None and v['p']['dep'] >= 2 and v['story']['fu']][-6:]:
        when = R.randint(1, v['p']['dep'] - 1)
        slot = free_slot(when)
        if slot and not any(f['p'] is v['p'] for f in follow_ups if f['status'] == 'UPCOMING'):
            taken.add((when, slot))
            follow_ups.append(dict(p=v['p'], day=when, slot=slot, reason=v['story']['fu'][2], status='UPCOMING', source='ENCOUNTER', made=(v['day'], v['slot']), by=v, visit=None))

# guests of the hotels who never needed the clinic (only in the hotel's own file)
for _ in range(110 if LIVE else 70):
    nat = R.choices(list(P), [P[x][0] for x in P])[0]
    arr = R.randint(FIRST - 4, LAST if LIVE else LAST - 9)
    dep = arr + R.choice([7, 7, 10, 14]) if LIVE or arr < LAST - 14 else arr + 7
    room = find_room(arr, dep)
    a = person(nat, R.random() < .5, R.randint(25, 68))
    a['address'] = f"{R.choice(P[nat][6])}, {P[nat][7]}"
    stay(a, room, arr, dep, True)
    if R.random() < .7:
        b = person(nat, a['sex'] == 'MALE', max(21, a['age'] + R.randint(-5, 4)), a['base'])
        b['address'] = a['address']
        stay(b, room, arr, dep, False)

# ===================================================================== checks before writing
assert max(per_day.values()) <= 4
assert len({(v['day'], v['slot']) for v in visits}) == len(visits), 'two patients in one slot'
for v in visits:
    p, names = v['p'], ' '.join(m[0] for m in v['rx'])
    text = f"{p['allergies']} {p['chronic']} {p['meds']}".lower()
    nsaid = 'Ibuprofen' in names or 'Diclofenac' in names
    assert not (nsaid and any(x in text for x in ('ibuprofen', 'aspirin', 'asthma', 'ramipril', 'bisoprolol', 'metformin'))), (p['name'], names)
    assert not ('Amoxicillin' in names and 'penicillin' in text), p['name']
    assert not (p['child'] and any(x in names for x in ('Loperamide', 'Ibuprofen', 'Metoclopramide', '500mg'))), (p['name'], names)
    assert p['arr'] is None or p['arr'] <= v['day'] <= p['dep'], p['name']
    assert len(v['c']) <= 200 and len(v['dx']) <= 200

# ===================================================================== SQL
out = []
w = out.append


# medicines the live site had on 29 Dec 2026, and the ones it knows under another name
HAS = {'Paracetamol 500mg', 'Ibuprofen 400mg', 'Amoxicillin 500mg', 'Cetirizine 10mg'}
SAME = {'Salbutamol 100mcg inhaler': 'Salbutamol'} if LIVE else {}
for v in visits:
    v['rx'] = [(SAME.get(m[0], m[0]), *m[1:]) for m in v['rx']]


class Raw(str):
    pass


def q(v):
    if v is None:
        return 'NULL'
    if isinstance(v, bool):
        return 'TRUE' if v else 'FALSE'
    if isinstance(v, (int, float, Raw)):
        return str(v)
    if isinstance(v, date):
        return f"DATE '{v}'"
    return "'" + str(v).replace("'", "''") + "'"


def D(n):
    return Raw('NULL' if n is None else f"(SELECT d FROM demo_history_day0) {'+' if n >= 0 else '-'} {abs(n)}")


def TS(n, hhmm):
    h, m = map(int, hhmm.split(':'))
    return Raw(f"CAST({D(n)} AS TIMESTAMP) + INTERVAL '{h * 60 + m}' MINUTE")


def SLOT(n, hhmm):
    return Raw(f"CAST({D(n)} AS VARCHAR(10)) || 'T{hhmm}'")


def values(table, rows):
    cols = list(rows[0])
    for i in range(0, len(rows), 40):
        w(f"INSERT INTO {table} ({', '.join(cols)}) VALUES")
        w(',\n'.join('    (' + ', '.join(q(r[c]) for c in cols) + ')' for r in rows[i:i + 40]) + ';')


def gone(s):
    """A stay that has ended (always in db/demo: rows of the future are not written there)."""
    return not LIVE or s['dep'] < 0


def select(table, row, source):
    w(f"INSERT INTO {table} ({', '.join(row)}) SELECT {', '.join(q(x) for x in row.values())} FROM {source};")


if LIVE:
    w("""-- =====================================================================================================
-- Published demonstration site only (db/live-history, loaded when FLYWAY_LOCATIONS names it): three months of clinic work.
-- SYNTHETIC: every name, phone, passport and story is made up. No emergency reports. NEVER load it for real patients.
-- Only adds rows. Generated by backend/tools/generate_clinic_history.py --live – change the script, not this file.
-- Day 0 = the day this file is loaded; the visits end the day before.
-- =====================================================================================================
CREATE TABLE demo_history_day0 (d DATE NOT NULL, last_stay BIGINT NOT NULL);
INSERT INTO demo_history_day0 (d, last_stay) SELECT CURRENT_DATE, COALESCE(MAX(g.id), 0) FROM hotel.guest_stays g;
""")
else:
    w(f"""-- =====================================================================================================
-- Demo data only (db/demo): about three months of ordinary clinic work before the three weeks of V906.
-- SYNTHETIC: every name, phone, passport and story is made up. No emergency reports.
-- Only adds rows. Generated by backend/tools/generate_clinic_history.py – change the script, not this file.
-- Day 0 = the first visit of V906. Rows of the last weeks that would lie today or in the future are removed again below.
-- =====================================================================================================
-- last_stay: V950 copied the stays with their old ids, so a new database has not moved the id counter of that table yet
-- (IdCounterRepair does it at the start of the server, after this file).
CREATE TABLE demo_history_day0 (d DATE NOT NULL, last_stay BIGINT NOT NULL);
INSERT INTO demo_history_day0 (d, last_stay)
SELECT COALESCE(MIN(CAST(e.visit_datetime AS DATE)), CURRENT_DATE - 18), (SELECT COALESCE(MAX(g.id), 0) FROM hotel.guest_stays g) FROM encounters e JOIN patients p ON p.id = e.patient_id
WHERE p.full_name = 'Claire Dubois';
""")
w('-- ---------- 1) Patients ----------')
values('patients', [dict(full_name=p['name'], date_of_birth=p['dob'], sex=p['sex'], nationality=p['nat'], phone=p['phone'] or p.get('parent_phone'), address=p['address'], patient_type=p['kind'], place_of_stay=p['place'], room=p['room'],
                         allergies=p['allergies'], allergy_status=p['allergy_status'], chronic_diseases=p['chronic'], current_medicines=p['meds'] or 'None', language=p['lang'], arrival_date=D(p['arr']), departure_date=D(p['dep']), passport_number=p['passport'],
                         created_at=TS(p['created'], '08:50')) for p in patients])
w('\n-- ---------- 2) Hotel stays' + ('' if LIVE else ' (all ended)') + ' and the clinic\'s own link for the guests who registered ----------')
values('hotel.guest_stays', [dict(id=Raw(f'(SELECT last_stay FROM demo_history_day0) + {n}'), guest_ref=s['p']['ref'], full_name=s['p']['name'], date_of_birth=s['p']['dob'], sex=s['p']['sex'], nationality=s['p']['nat'], phone=s['p']['phone'], address=s['p']['address'], language=s['p']['lang'], passport_number=s['p']['passport'],
                                  main_guest=s['main'], room=s['room'], hotel=HOTELS[s['room'][:2]], arrival_date=D(s['arr']), planned_departure=D(s['dep']), checked_in_at=TS(s['arr'], '14:30'), checked_out_at=TS(s['dep'], '11:15') if gone(s) else None, check_out_type='HOTEL' if gone(s) else None) for n, s in enumerate(stays, 1)])
for s in stays:
    if s['guardian']:
        w(f"UPDATE hotel.guest_stays SET guardian_stay_id = (SELECT g.id FROM hotel.guest_stays g WHERE g.guest_ref = {q(s['guardian']['ref'])}) WHERE guest_ref = {q(s['p']['ref'])};")
if LIVE:  # an occupied room has its login; nobody knows the password until the hotel sets one
    for s in stays:
        if s['main'] and not gone(s):
            room = s['room'].lower()
            select('users', dict(full_name=s['p']['name'], username=room, password_hash='!', role='PATIENT', active=True, check_out_date=D(s['dep']), must_change_password=True), f"demo_history_day0 WHERE NOT EXISTS (SELECT 1 FROM users u WHERE u.username = {q(room)})")
    w("UPDATE hotel.guest_stays SET room_account_id = (SELECT u.id FROM users u WHERE u.username = LOWER(guest_stays.room))\nWHERE checked_out_at IS NULL AND id > (SELECT last_stay FROM demo_history_day0);")
w("INSERT INTO patient_stays (guest_ref, patient_id, room, hotel, arrival_date, planned_departure, ended_at)\nSELECT s.guest_ref, p.id, s.room, s.hotel, s.arrival_date, s.planned_departure, s.checked_out_at FROM hotel.guest_stays s\n"
  "JOIN patients p ON p.passport_number = s.passport_number AND p.full_name = s.full_name\nWHERE s.guest_ref IN (" + ', '.join(q(s['p']['ref']) for s in stays if s['p'] in patients) + ');')
if LIVE:
    # the medicines the site does not have yet, with the label data of V906 and V908 (the alerts need it)
    w('\n-- ---------- Medicines that are missing ----------')
    v906 = open(os.path.join(DB, 'demo', 'V906__realistic_demo_data.sql'), encoding='utf-8').read()
    v908 = open(os.path.join(DB, 'demo', 'V908__demo_reload_label_facts.sql'), encoding='utf-8').read()
    LEFT = {m: int(n) for m, n in re.findall(r"name = '([^']+)'\), '[A-Z]+-\d+', (\d+),", v906)}
    block = v906[v906.index('INSERT INTO medications (name'):]
    ADDED = [m for m in re.findall(r"\('([^']+)', '([A-Z_]+)', (\d+)\)", block[:block.index(';')]) if m[0] not in HAS and m[0] not in SAME]
    w('CREATE TABLE demo_history_new_medicine (name VARCHAR(200) NOT NULL);')
    for name, kind, least in ADDED:
        w(f"INSERT INTO demo_history_new_medicine (name) SELECT {q(name)} FROM demo_history_day0 WHERE NOT EXISTS (SELECT 1 FROM medications m WHERE m.name = {q(name)});")
        select('medications', dict(name=name, type=kind, min_quantity=int(least)), f"demo_history_new_medicine n WHERE n.name = {q(name)}")
    for line in v908.splitlines():
        if any(line.endswith(f"name = {q(m[0])};") for m in ADDED) and not line.startswith('DELETE'):
            w(line[:-1] + ' AND name IN (SELECT n.name FROM demo_history_new_medicine n);')
    w('DROP TABLE demo_history_new_medicine;')
w('\n-- ---------- 3) Visits ----------')
for v in visits:
    src = f"patients p, users u, classifications c WHERE p.passport_number = {q(v['p']['passport'])} AND p.full_name = {q(v['p']['name'])} AND u.username = 'doctor' AND c.name = {q(v['story']['cls'])}"
    select('encounters', dict(patient_id=Raw('p.id'), doctor_id=Raw('u.id'), classification_id=Raw('c.id'), visit_datetime=TS(v['day'], v['slot']), complaint=v['c'], history=v['h'], examination=v['e'], diagnosis=v['dx'], diagnosis_status='CONFIRMED',
                              treatment='; '.join(v['t']) or None, instructions='; '.join(v['i']), submission_id=v['key']), src)
    e = f"encounters e WHERE e.submission_id = {q(v['key'])}"
    items = [('MAIN_COMPLAINT', v['c'], None), ('DIAGNOSIS', v['dx'], None)] + [('TREATMENT', x, None) for x in v['t']] + [('INSTRUCTION', x, None) for x in v['i']] + [('INVESTIGATION', a, b) for a, b in v['inv']]
    for i, (kind, label, cat) in enumerate(items):
        select('encounter_items', dict(encounter_id=Raw('e.id'), kind=kind, label=label, category=cat, position=i), e)
    t, sy, di, pu, rr, sp, kg = v['vit']
    select('vital_signs', dict(encounter_id=Raw('e.id'), temperature=t, systolic=sy, diastolic=di, pulse=pu, respiratory_rate=rr, spo2=sp, weight=kg, consciousness='A', on_oxygen=False), e)
    for m, qty, dose, often, days in v['rx']:
        select('prescriptions', dict(encounter_id=Raw('e.id'), medication_id=Raw('m.id'), quantity=qty, dose=dose, frequency=often, duration_days=days), f"encounters e, medications m WHERE e.submission_id = {q(v['key'])} AND m.name = {q(m)}")
w('\n-- ---------- 4) Follow-ups planned at a visit, and appointments booked in the portal ----------')
for f in follow_ups:
    origin = f"e.submission_id = {q(f['by']['key'])}" if f['by'] else f"e.submission_id = {q(f['visit']['key'])}"
    slot = SLOT(f['day'], f['slot'])
    select('follow_ups', dict(patient_id=Raw('e.patient_id'), encounter_id=Raw('e.id') if f['by'] else None, source=f['source'], appointment_date=D(f['day']), appointment_time=Raw(f"TIME '{f['slot']}:00'"), reason=f['reason'], status=f['status'],
                              cancelled_by='PATIENT' if f['status'] == 'CANCELLED' else None, booked_slot=None if f['status'] == 'CANCELLED' else slot, created_at=TS(*f['made'])),
           f"encounters e WHERE {origin} AND NOT EXISTS (SELECT 1 FROM follow_ups x WHERE x.booked_slot = {slot})")
    if f['visit']:
        w(f"UPDATE encounters SET follow_up_id = (SELECT f.id FROM follow_ups f WHERE f.booked_slot = {slot}) WHERE submission_id = {q(f['visit']['key'])};")
w('\n-- ---------- 5) Paper intake forms entered by the nurse ----------')
ASK = {'Gastrointestinal': 7, 'Respiratory': 2, 'Injury / Trauma': 11, 'Skin & Allergy': 10, 'Heat-related': 9, 'Cardiac': 13, 'Other': 13}
for v in intakes:
    p = v['p']
    yes = {ASK[v['story']['cls']]: None}
    if v['story']['dx'].startswith(("Swimmer", 'Conjunct')):
        yes = {12: None}
    if INSURER[p['nat']]:
        yes[31] = INSURER[p['nat']]
    a, c = (p['allergies'] or '').lower(), (p['chronic'] or '').lower()
    if a:
        yes[17 if any(x in a for x in ('peanut', 'shell', 'egg')) else 16 if any(x in a for x in ('ibu', 'aspirin')) else 15 if 'penicillin' in a or 'sulfa' in a else 14] = p['allergies']
        if 16 in yes or 15 in yes:
            yes[14] = p['allergies']
    if p['meds']:
        yes[19] = p['meds']
        yes[21 if 'pressure' in c else 22 if 'diabetes' in c else 24 if 'asthma' in c else 27] = p['chronic']
    answers = {str(n): {'answer': 'YES', 'details': yes[n]} if n in yes else {'answer': 'NO', 'details': None} for n in range(1, 32) if n not in (29, 30) or p['sex'] == 'FEMALE'}
    select('intake_forms', dict(patient_id=Raw('p.id'), language=p['lang'], signed_date=D(v['day']), entered_by=Raw('u.id'), created_at=TS(v['day'], v['slot']), submitted_by_patient=False, answers=json.dumps(answers, ensure_ascii=False)),
           f"patients p, users u WHERE p.passport_number = {q(p['passport'])} AND p.full_name = {q(p['name'])} AND u.username = {q('nurse' if LIVE else R.choice(['nurse', 'nurse2', 'nurse3']))}")
late = [p for p in patients if p['created'] > 0]
if not LIVE:
    w("""
-- ---------- 6) Take out what would lie today or in the future ----------
DELETE FROM encounter_items WHERE encounter_id IN (SELECT id FROM encounters WHERE submission_id LIKE 'history-%' AND visit_datetime >= CURRENT_DATE);
DELETE FROM vital_signs WHERE encounter_id IN (SELECT id FROM encounters WHERE submission_id LIKE 'history-%' AND visit_datetime >= CURRENT_DATE);
DELETE FROM prescriptions WHERE encounter_id IN (SELECT id FROM encounters WHERE submission_id LIKE 'history-%' AND visit_datetime >= CURRENT_DATE);
DELETE FROM encounters WHERE submission_id LIKE 'history-%' AND visit_datetime >= CURRENT_DATE;""")
    w(f"DELETE FROM patients WHERE created_at >= CURRENT_DATE AND passport_number IN ({', '.join(q(p['passport']) for p in late)})\n    AND NOT EXISTS (SELECT 1 FROM encounters e WHERE e.patient_id = patients.id);")
w('\n-- ---------- 7) Stock: the deliveries of that time, every medicine given out, and what the stock count removed ----------')
need = Counter()
for v in visits:
    for m, qty, *_ in v['rx']:
        need[m] += qty
PACK = {'TABLET': 20, 'OTHER': 5}
codes = {}
for m, n in sorted(need.items()):
    code = {'Hydrocortisone 1% cream': 'HYC', 'Paracetamol syrup 120mg/5ml': 'PSY', 'Diclofenac 1% gel': 'DGE', 'Amoxicillin/clavulanic acid 625mg': 'AMC'}.get(m, 'ORS' if 'rehydration' in m else m[:3].upper()) + f'-26{R.randint(1, 4):02d}'
    codes[m] = code
    if LIVE:
        continue
    pack = 20 if max(q_ for v in visits for a, q_, *_ in v['rx'] if a == m) > 1 else 5
    w(f"INSERT INTO medication_batches (medication_id, batch_number, quantity, expiry_date) SELECT m.id, {q(code)}, 0, {D(R.randint(230, 330))} FROM medications m\n    WHERE m.name = {q(m)} AND NOT EXISTS (SELECT 1 FROM medication_batches b WHERE b.medication_id = m.id AND b.batch_number = {q(code)});")
    select('stock_movements', dict(batch_id=Raw('b.id'), type='RECEIVED', quantity=(n // pack + 1) * pack, user_id=Raw('u.id'), note='Delivery from the pharmacy wholesaler', created_at=TS(FIRST - R.randint(3, 6), '09:20')),
           f"medication_batches b JOIN medications m ON m.id = b.medication_id, users u WHERE m.name = {q(m)} AND b.batch_number = {q(code)} AND u.username = 'nurse'")
if LIVE:  # two deliveries; what was not given out is the stock of today
    for m in sorted(set(need) | {x[0] for x in ADDED}):
        code = codes.get(m) or m[:3].upper() + '-2605'
        codes[m] = code
        early = sum(x[1] for v in visits if v['day'] < -45 for x in v['rx'] if x[0] == m)
        pack = 20 if LEFT.get(m, 0) > 35 else 5
        first = (early // pack + 1) * pack
        total = max(first + pack, -(-(need[m] + (LEFT[m] if m not in HAS and m in LEFT else 0)) // pack) * pack)
        w(f"INSERT INTO medication_batches (medication_id, batch_number, quantity, expiry_date) SELECT m.id, {q(code)}, {total - need[m]}, {D(R.randint(230, 330))} FROM medications m WHERE m.name = {q(m)};")
        for amount, day in ((first, FIRST - 3), (total - first, -46)):
            select('stock_movements', dict(batch_id=Raw('b.id'), type='RECEIVED', quantity=amount, user_id=Raw('u.id'), note='Delivery from the pharmacy wholesaler', created_at=TS(day, '09:20')),
                   f"medication_batches b JOIN medications m ON m.id = b.medication_id, users u WHERE m.name = {q(m)} AND b.batch_number = {q(code)} AND u.username = 'nurse'")
batch_list = ', '.join(q(c) for c in codes.values())
w(f"""INSERT INTO stock_movements (batch_id, type, quantity, user_id, prescription_id, note, created_at)
SELECT b.id, 'DISPENSED', -r.quantity, e.doctor_id, r.id, 'Prescription', e.visit_datetime FROM encounters e
JOIN prescriptions r ON r.encounter_id = e.id JOIN medication_batches b ON b.medication_id = r.medication_id AND b.batch_number IN ({batch_list})
WHERE e.submission_id LIKE 'history-%';""")
if not LIVE:
    w(f"""INSERT INTO stock_movements (batch_id, type, quantity, user_id, note, created_at)
SELECT b.id, 'ADJUSTED', -SUM(s.quantity), MAX(s.user_id), 'Stock count: opened and damaged packs removed', CAST(CURRENT_DATE - 1 AS TIMESTAMP) + INTERVAL '690' MINUTE
FROM medication_batches b JOIN stock_movements s ON s.batch_id = b.id WHERE b.batch_number IN ({batch_list}) GROUP BY b.id HAVING SUM(s.quantity) <> 0;
""")
w(('\n' if LIVE else '') + 'DROP TABLE demo_history_day0;')
os.makedirs(os.path.dirname(OUT), exist_ok=True)
with open(OUT, 'w', encoding='utf-8', newline='\n') as f:
    f.write('\n'.join(out) + '\n')
if __name__ == '__main__':
    old = [v for v in visits if v['day'] < 0]
    print(f'{len(patients)} patients ({len(late)} recent), {len(visits)} visits ({len(old)} before V906), {len(follow_ups)} follow-ups {dict(Counter(f["status"] for f in follow_ups))}, {len(intakes)} intake forms, {len(stays)} hotel stays')
    print(Counter(v['story']['cls'] for v in visits), len({v['c'] for v in visits}), 'different complaints;', os.path.getsize(OUT) // 1024, 'KB')
    for v in R.sample(old, 6):
        print('-', v['p']['name'], v['p']['age'], v['p']['nat'], '|', v['c'], '|', v['h'], '|', v['e'], '|', v['dx'], '|', v['vit'], [m[:3] for m in v['rx']])
