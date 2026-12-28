# GuestCare – Rule-Based Decision Support System (DSS): proposal for review

**Status (26 December 2026):** built and tested; see sections 10–12. Sections 1–9 are the original proposal of 15 December. Every clinical rule is still **pending physician approval**.
**Prepared:** 15 Dec 2026 (all sources accessed on this date).
**Review needed from:** the team (architecture, database changes) and the clinic doctor (every rule marked *Pending*).

Contents
1. Analysis of the existing codebase
2. Proposed DSS architecture
3. Medical references: retrieved, reviewed, and not accessible
4. Rule Knowledge Base
5. Existing database fields the DSS will use
6. Required database changes
7. Patient management review (no logic changed)
8. Implementation and testing plan
9. Limitations and decisions we need from you
10. Implementation status (16 December)
11. Update of 16 December
12. Update of 26 December: all medicines, suggestions

---

## 1. Analysis of the existing codebase

| Area | What exists today | What it means for the DSS |
|---|---|---|
| Visit form (`src/pages/Encounter/Encounter.js`, `EncounterService`) | Complaint, history, examination, diagnosis, classification and vital signs: temperature °C, systolic/diastolic mmHg, pulse /min, respiratory rate /min, SpO2 %, weight kg. | NEWS2 also needs **level of consciousness (ACVPU)** and **air or supplemental oxygen**. Neither field exists. |
| Hard-coded vital warnings (`Encounter.js`) | "Fever" if temperature ≥ 38; "Low oxygen saturation" if SpO2 < 94. No source is recorded. | These will be replaced by Knowledge Base rules, so no medical threshold stays hard-coded in a page. |
| Allergy check (`AllergyChecker.java`, `src/utils/allergyCheck.js`) | Matches allergy words against the **medicine name**, plus a small hand-made group list (penicillin, NSAID, sulfa …). No source is recorded. | Replaced by matching on **active ingredients** and on cross-reactivity classes **quoted from the DailyMed labels**. |
| Medicines (`medications`, `medication_batches`, `stock_movements`) | Name, form and minimum stock; batches with expiry; dispensing takes the earliest-expiring batch first; stock and expiry alerts already exist. | There is **no active ingredient, no standard identifier and no label link**. Matching by name only is not safe (e.g. "Paracetamol" vs "acetaminophen"). |
| Patient record (`patients`) | Free text: `allergies`, `chronic_diseases`, `current_medicines`; plus date of birth and sex. | There is **no pregnancy status**. Conditions and allergies are free text, so matching can only say "possible match – confirm". |
| Statistics (`StatisticsService`, `src/pages/Statistics`) | Monthly counts by classification, nationality, place of stay and patient type; cases per day. | Classifications such as Gastrointestinal, Respiratory and Heat-related are a usable syndrome grouping. `guest_stays` gives the hotel, room and nightly occupancy needed for rates. There is **no "building" field**. |
| AI (Gemini chatbot, intake scan) | Generative AI in the patient portal and the intake scan. | The DSS will **not** use it. The DSS is a separate deterministic rule engine. |

---

## 2. Proposed DSS architecture

```
React (existing pages)                       Spring Boot  – new package com.resortclinic.backend.dss
────────────────────────                     ───────────────────────────────────────────────────────
Encounter page  ── draft visit (debounced) ─▶ POST /api/dss/encounter          ┐
  "Decision support" side panel                                                │  WorkingMemory
Prescription section ── each line ─────────▶ POST /api/dss/prescription       ├─▶ (facts of THIS patient /
  safety box + interruptive dialog (critical)                                 │   visit / prescription,
Monthly Statistics ── month ───────────────▶ GET  /api/dss/surveillance?month  ┘   never saved)
  "Unusual patterns" cards + chart                      │
                                                        ▼
Doctor: Clinic settings ─ "Rules" tab  ◀──▶  /api/dss/rules   InferenceEngine ──▶ ExplanationComponent
  (approve / activate rules)                     │            (IF-THEN over      (why it fired: inputs,
                                                 ▼             facts)             threshold, source,
                                           KnowledgeBase                          section, version)
                                     dss_rules + drug_label_facts (database)
```

- **Knowledge Base.** Stored in the database (`dss_rules`, `drug_label_facts`) and seeded by Flyway.
  - Each rule is **data, not code**: parameter, operator, threshold and unit, population, exceptions, severity, source, approval and active status.
  - The engine has a small fixed set of condition types (`RANGE`, `MISSING`, `AGE`, `PREGNANCY`, `TEXT_MATCH`, `INGREDIENT_MATCH`, `CLASS_MATCH`, `PAIR`, `COUNT_VS_BASELINE`). Each rule fills these in.
- **Inference Engine.** A forward pass over the facts. Every rule is evaluated and produces either `fired`, `not fired`, or `could not evaluate (missing X)`.
  - The engine never diagnoses or prescribes. Every output is a *recommendation to consider*.
- **Working Memory.** An immutable record built per request, for example `EncounterFacts`: age, pregnancy, vitals with units, ACVPU, oxygen, allergies, conditions, current medicines and draft prescriptions.
  - Nothing is stored unless the doctor saves the visit.
- **Explanation Component.** Each result carries the rule ID, the values that matched, the threshold, the source title, section, URL, version and access date, and the evidence type (Evidence-based / Operational / Experimental).
- **Recommendation Interface.** No new DSS page; it is built into existing pages.
  - The encounter page gets a side panel that updates as the doctor types.
  - The prescription section gets a safety box.
  - The monthly statistics page gets cards and a chart.
  - Only **critical** results (an allergy-to-ingredient match, or a NEWS2 total of 7 or more once approved) open a dialog that asks the doctor to confirm.
  - The same rule is shown **once per visit**: results are keyed by visit and rule.
- **Approval gate.** A rule fires for real patients only when `approval_status = APPROVED` **and** `active = true`.
  - The **demo database** (V9xx demo data) may run pending rules, with the label *"Pending physician approval – not for clinical use"*.
  - Only the DOCTOR role can approve rules.
- **Roles and privacy.** Every `/api/dss/**` endpoint is DOCTOR/NURSE only (prescription checks: DOCTOR). Patients never see DSS output, and the existing role checks stay as they are.

---

## 3. Medical references: retrieved, reviewed, and not accessible

| Source | URL | Version / date | Accessed 15 Dec 2026? | What was read |
|---|---|---|---|---|
| RCP – National Early Warning Score (NEWS) 2, resource page | https://rcp.ac.uk/resources/national-early-warning-score-news-2/ | "Working party report", 19 Dec 2017 | **Yes** | Scope, six parameters, +2 for supplemental oxygen, "should supplement clinical judgement". |
| RCP – NEWS2 full report (PDF) | https://rcp.ac.uk/media/a4ibkkbf/news2-final-report_0_0.pdf | Updated report of a working party, Dec 2017 | **Yes** (text extracted locally) | Recommendations 1–8 (incl. rec 2: not for age < 16 or pregnancy; rec 3: spinal cord injury caution; rec 25: Scale 2 only for confirmed hypercapnic respiratory failure); primary-care statements; FAQ 7 (pregnancy up to 20 weeks). |
| RCP – NEWS2 Chart 1 (scoring), Chart 2 (thresholds and triggers), Chart 4 (clinical response) | https://rcp.ac.uk/media/alxev00t/news2-chart-1_the-news-scoring-system_0_0.pdf · …/2acdezkd/news2-chart-2_news-thresholds-and-triggers_0.pdf · …/mrllczrj/news2-chart-4_clinical-response-to-news-trigger-thresholds_0.pdf | © RCP 2017 | **Yes** (text extracted locally) | All parameter bands and scores; aggregate bands 0–4 / red score 3 / 5–6 / 7+; response wording. The extraction lost the ≤ and ≥ symbols. Bands were read from the chart columns and must be checked against the chart image during approval. |
| RCP – NEWS2 additional implementation guidance | https://rcp.ac.uk/resources/news2-additional-implementation-guidance/ (page dated 21 Apr 2021); PDF "Update: March 2020" | March 2020 | **Yes** | **"For patients in community settings: Thresholds for actions have not been determined. Further research is required."** NEWS2 may help the clinician judge urgency. |
| NICE NG51 Suspected sepsis | https://www.nice.org.uk/guidance/ng51 | – | **No – HTTP 403 (automated access refused)** | Nothing. No NG51 rule is proposed until the text is provided. |
| NICE NG136 Hypertension in adults | https://www.nice.org.uk/guidance/ng136 | – | **No – HTTP 403** | Nothing. |
| NICE NG143 Fever in under 5s | https://www.nice.org.uk/guidance/ng143 | – | **No – HTTP 403** | Nothing. |
| IFRC International First Aid, Resuscitation and Education Guidelines 2020 | https://www.ifrc.org/ | – | **No – HTTP 403** | Nothing (heat illness and anaphylaxis first aid not reviewed). |
| CDC Field Epidemiology Manual – Ch. 3 Conducting a Field Investigation | https://www.cdc.gov/field-epi-manual/php/chapters/field-investigation.html | Page dated 6 Jan 2025 | **Yes** | Outbreak = more cases than expected in an area/group/period; Step 3: compare with the immediately preceding period or the same period last year, and calculate rates when possible; Step 4: case definition = condition + period + setting; the 10 steps. **No numeric outbreak threshold is given.** |
| CDC Field Epidemiology Manual – Ch. 23 Acute Enteric Disease Outbreaks | https://www.cdc.gov/field-epi-manual/php/chapters/acute-enteric-disease.html | Page dated 8 Aug 2024 | **Yes** | Cluster = "a higher number of persons than expected … in a given period and area"; outbreak = cluster with a common exposure; case definitions start broad and are refined; ends when new cases return to the expected number. **No diarrhoea definition and no numeric threshold.** |
| DailyMed web services | https://dailymed.nlm.nih.gov/dailymed/app-support-web-services.cfm | – | **Yes** | `spls.json` search and `spls/{setid}.xml` label download. Labels give UNII codes; no interaction engine. |
| DailyMed labels (one current label per ingredient) | see table 4.4 | version and date per label | **Yes**, except where marked | Contraindications, named interactions, pregnancy statements. |

**How DailyMed text was read.** Long label XML was returned partly verbatim and partly as an automated summary.
- Items marked **[V]** were read verbatim.
- Items marked **[S]** came from the summary and **must be re-checked in the label before approval**.

**Not in DailyMed:** fusidic acid cream, hyoscine butylbromide tablets, chloramphenicol eye drops. No label-based check is possible for these three.

---

## 4. Rule Knowledge Base

Columns: **ID · IF (condition, units) · THEN (recommendation) · population / exceptions · severity · source (section) · type · approval**.

**Severity levels**
- *Info*: shown in the panel.
- *Warning*: highlighted in the panel.
- *High*: highlighted at the top of the panel.
- *Critical*: a dialog that needs a confirmation and an optional reason.

**Rule types**
- **E** = evidence-based, taken from the source.
- **O** = operational or data-quality rule (no medical claim).
- **X** = experimental detection threshold chosen by us. It is **not** from the source and must say so on screen.

Every rule's approval status is **Pending** until the doctor approves it.

### 4.1 Clinical decision support (Doctor portal → New visit)

| ID | IF | THEN | Population / exceptions | Sev. | Source | Type |
|---|---|---|---|---|---|---|
| CDS-01 | All six NEWS2 parameters + air/oxygen recorded | Show NEWS2 total and each parameter's sub-score (bands below). Text: "Aid to clinical judgement – RCP: action thresholds for community settings have not been determined." | Age ≥ 16. **Not** if pregnant (RCP rec 2; FAQ 7 allows up to 20 weeks – doctor to decide which). Caution if spinal cord injury (rec 3). | Info | RCP NEWS2 2017, Chart 1; Additional guidance Mar 2020 ("community settings") | E |
| CDS-02 | Any single NEWS2 parameter scores 3 ("red score") | "Red score in ‹parameter› (‹value› ‹unit›). In hospital this is the key threshold for urgent response; consider urgent clinical review." | As CDS-01 | Warning | Chart 2 ("Red score … Key threshold for urgent response"); Chart 4 | E (hospital wording) |
| CDS-03 | NEWS2 total 5–6 | "Medium clinical risk (NEWS2 5–6). RCP: for primary/community care, clinical pathways that ensure urgent access to an appropriate level of care should be defined – follow the clinic's escalation pathway." | As CDS-01 | High | Chart 2 (5–6 = medium); Final report summary ("for primary care, prehospital or community care, clinical care pathways … should be defined") | E + clinic pathway to be written by doctor |
| CDS-04 | NEWS2 total ≥ 7 | "High clinical risk (NEWS2 ≥ 7). Hospital guidance: emergency assessment; consider transfer to a higher level of care." | As CDS-01 | **Critical** | Chart 2 (7+ = high); Chart 4 (emergency response threshold) | E (hospital wording) |
| CDS-05 | Age < 16, or pregnant | "NEWS2 not calculated: RCP – NEWS should not be used in children < 16 or in pregnancy." The raw vitals are still shown; no score. | – | Info | Final report, recommendation 2 | E |
| CDS-06 | `chronic_diseases` text mentions COPD / hypercapnic | "SpO2 Scale 2 applies only if hypercapnic respiratory failure was confirmed on blood gas and a target of 88–92% is prescribed – confirm; otherwise Scale 1 is used." | Text match = possible, not certain | Info | Final report, recommendation 25 | E (trigger is O) |
| CDS-07 | `chronic_diseases` mentions spinal cord injury / tetraplegia / paraplegia | "NEWS2 may be unreliable (autonomic disturbance) – use with caution." | – | Info | Final report, recommendation 3 | E |
| CDS-08 | A NEWS2 parameter is missing | "NEWS2 not calculated – missing: ‹list›." | – | Info | – | O |
| CDS-09 | Value outside a plausible range (proposed: temperature 30–45 °C, SpO2 50–100 %, pulse 20–250, resp. rate 4–70, systolic 50–300) | "Check the value – possibly a typing error." | – | Warning | none (data-entry check) | O – limits to be confirmed by doctor |
| CDS-10 | Patient has allergies / chronic diseases / current medicines recorded | Pin them at the top of the panel ("Relevant history"). | – | Info | – | O |
| CDS-11 | `allergies` is empty (unknown, not "None") | "Allergy status not recorded – ask before prescribing." | – | Warning | – | O |

**NEWS2 scoring bands** (Chart 1; Scale 1). Score 3 / 2 / 1 / **0** / 1 / 2 / 3:

| Parameter (unit) | 3 | 2 | 1 | **0** | 1 | 2 | 3 |
|---|---|---|---|---|---|---|---|
| Respiration rate (/min) | ≤ 8 | | 9–11 | **12–20** | | 21–24 | ≥ 25 |
| SpO2 Scale 1 (%) | ≤ 91 | 92–93 | 94–95 | **≥ 96** | | | |
| SpO2 Scale 2 (%) | ≤ 83 | 84–85 | 86–87 | **88–92, or ≥ 93 on air** | 93–94 on O2 | 95–96 on O2 | ≥ 97 on O2 |
| Air or oxygen | | Oxygen | | **Air** | | | |
| Systolic BP (mmHg) | ≤ 90 | 91–100 | 101–110 | **111–219** | | | ≥ 220 |
| Pulse (/min) | ≤ 40 | | 41–50 | **51–90** | 91–110 | 111–130 | ≥ 131 |
| Consciousness | | | | **Alert** | | | CVPU |
| Temperature (°C) | ≤ 35.0 | | 35.1–36.0 | **36.1–38.0** | 38.1–39.0 | ≥ 39.1 | |

**Thresholds at a boundary** (e.g. SpO2 exactly 96, pulse exactly 90) follow the band that contains the value. The tests in 8.2 cover every boundary.

**Not proposed, because the source could not be accessed:**
- NICE NG51 sepsis risk criteria (adults and children).
- NICE NG136 blood-pressure thresholds.
- NICE NG143 fever-in-under-5s traffic light.
- IFRC heat-illness and anaphylaxis first-aid recommendations.

These are the rules most useful for children, high blood pressure and heat illness in a resort. **If you paste or upload the guideline text, I will add them with exact section numbers.**

### 4.2 Medication safety (Visit → Prescription)

| ID | IF | THEN | Exceptions | Sev. | Source | Type |
|---|---|---|---|---|---|---|
| MED-01 | A patient allergy matches an **active ingredient** of the medicine (via `medication_ingredients`) | "Allergy: ‹allergy› – ‹medicine› contains ‹ingredient›. Label: contraindicated in known hypersensitivity." Confirmation is required. | Free-text allergy → "possible match" wording | **Critical** | Contraindications of each label in 4.4 | E |
| MED-02 | A patient allergy matches a **class named in the label** (table 4.4 "class terms") | "‹medicine›: label contraindicates use after hypersensitivity to ‹class›." | Free text → possible match | **Critical** | Label Contraindications (per drug, 4.4) | E |
| MED-03 | A patient condition or age matches a **label contraindication** (table 4.4) | "‹medicine› is contraindicated in ‹condition› (label section)." | Age rules are exact (date of birth). Condition rules are text matches, so they say "possible – confirm". | High | Label Contraindications | E |
| MED-04 | Pregnant and gestation ≥ 30 weeks, and ibuprofen | "Ibuprofen label: avoid NSAIDs at about 30 weeks gestation and later." | Needs pregnancy fields (section 6) | High | Ibuprofen label, Warnings – Fetal toxicity **[S]** | E |
| MED-05 | Pregnant ≥ 20 weeks, and diclofenac gel | "Diclofenac gel label: do not use at 20 weeks or later unless directed by a doctor." | – | Warning | Diclofenac 1 % gel OTC label, Warnings **[V]** | E |
| MED-06 | Pregnant "approaching or at term", premature infant, or infant < 2 months, and silver sulfadiazine | "Silver sulfadiazine label: should not be used (kernicterus risk)." | "At term" needs gestation weeks; the doctor to define the cut-off | High | Silvadene label, Contraindications **[V]** | E |
| MED-07 | Same **active ingredient** twice: in this prescription, or in the prescription and `current_medicines` | "Duplicate ingredient ‹x›." For acetaminophen: "Label: do not use with any other drug containing acetaminophen." | `current_medicines` is free text → possible match | High | Generic rule (O); acetaminophen OTC label "Do not use" **[V]** | O + E |
| MED-08 | Two NSAIDs together (ibuprofen, diclofenac tablet/injection/gel, aspirin in current medicines) | "Ibuprofen label: concurrent aspirin and an NSAID increase the risk of serious GI events. Diclofenac gel label: stomach-bleeding warning with other NSAIDs." | – | Warning | Ibuprofen label Warnings **[V]**; diclofenac gel label **[V]** | E |
| MED-09 | Hydrocortisone injection + aspirin or another NSAID | "Hydrocortisone label: concomitant aspirin/NSAIDs increase the risk of GI side effects." | – | Warning | Solu-Cortef label, Precautions/Interactions **[V]** | E |
| MED-10 | `current_medicines` mentions warfarin, and the prescription is ibuprofen / azithromycin / omeprazole / hydrocortisone / acetaminophen | Show the label sentence for that drug (e.g. hydrocortisone: "inhibition of response to warfarin"; azithromycin: may increase coagulation times – monitor PT). | Text match → possible | Warning | Each label's Interactions (**[V]** hydrocortisone, acetaminophen OTC; **[S]** ibuprofen, azithromycin, omeprazole) | E |
| MED-11 | `current_medicines` mentions tizanidine, and ciprofloxacin | "Ciprofloxacin label: concomitant tizanidine is contraindicated." | – | **Critical** | Ciprofloxacin label, 4.2 **[S]** | E |
| MED-12 | Any **other** pair of medicines | "Interaction check not performed – DailyMed labels are not an interaction database." The check is shown as *not performed*, not as *safe*. | – | Info | DailyMed (method limitation) | O |
| MED-13 | Medicine not in DailyMed (fusidic acid, hyoscine butylbromide, chloramphenicol eye drops) | "Label-based safety check unavailable for this medicine." | – | Info | – | O |
| MED-14 | Quantity > usable stock (non-expired batches) | "Only ‹n› in stock." Prescribing is blocked, as today. | – | High | – | O (existing) |
| MED-15 | The only batch is expired; or the batch that will be used expires before the end of the course | "Expired stock excluded" / "Batch expires on ‹date›, during the course." | – | Warning | – | O (extends existing) |
| MED-16 | Patient allergy status empty | "Allergy check incomplete – allergy status unknown." | – | Warning | – | O |

**Result wording.** Each prescription line shows one of:
- **Checked – no issues found**, when every applicable check ran;
- **Issues found**;
- **Check incomplete**, listing what was missing: allergy status unknown, pregnancy unknown, no label, or interaction not covered.

### 4.3 Disease trend and possible-cluster detection (Monthly Statistics)

| ID | IF | THEN | Notes | Sev. | Source | Type |
|---|---|---|---|---|---|---|
| SUR-01 | **Case definition:** a distinct patient with ≥ 1 visit whose classification is Gastrointestinal / Respiratory / Heat-related in the period. Repeat visits by the same patient within 14 days = **one episode**. | Count episodes, not visits. | 14 days is our choice. | – | CDC FEM Ch. 3 Step 4 (case definition = condition + period + setting; flexible, refined later) | E (method) + X (14 days) |
| SUR-02 | **Place:** hotel and room taken from the guest's open `guest_stays` row on the visit date (staff → "Staff housing", external → "Outside hotels"). | Group by hotel, room, classification and week. | No building field exists. Rooms of one family = one household. | – | CDC Ch. 3 Step 5 (time, place, person) | O |
| SUR-03 | **Baseline:** mean weekly episodes for the same classification and hotel in the **4 preceding weeks**, and the **same weeks last year** when the data exist | Show current vs expected for each group. | – | – | CDC Ch. 3 Step 3 (compare with preceding period or same period last year) | E (method) |
| SUR-04 | **Rate:** episodes per 1,000 guest-nights (from `guest_stays`) | Show alongside the count, so a full hotel is not mistaken for an outbreak. | Hidden when occupancy is unknown | – | CDC Ch. 3 Step 3 ("calculating occurrence rates, when possible") | E (method) |
| SUR-05 | Current 7-day episodes ≥ 3 **and** ≥ 2 × baseline (or the rate ≥ 2 × the baseline rate) | Card "Possible cluster – needs investigation": classification, hotel, dates, number of distinct patients, baseline, the reason, and the checklist (SUR-08). | **The numbers 3 and 2× are ours, not CDC's.** Shown on screen as "experimental threshold". | High | No numeric threshold in CDC FEM | **X** |
| SUR-06 | ≥ 2 episodes of the same classification in **different** rooms of the same hotel within 72 h | "Possible common exposure in ‹hotel› – compare times, places, meals and pool." | Same room only → "household" note, not a cluster | Warning | CDC Ch. 23 (cluster = more persons than expected, same illness, given period and area) | X (2 / 72 h) |
| SUR-07 | Fewer than 4 complete weeks of visit history for the hotel (or no last-year data, for SUR-03b) | "Insufficient historical data – no comparison made." No cluster card. | Avoids false alarms in a new system | Info | CDC Ch. 3 Step 3 (needs an expected count) | O |
| SUR-08 | A cluster card is shown | Recommendations, wording from CDC Ch. 3 steps: confirm the diagnoses; check the excess against expected numbers; write a case definition; list cases (line list) and draw an epidemic curve; consider control measures now; inform the responsible public-health authority **as local rules require**. | "Possible cluster", **never** "outbreak confirmed" or a cause | – | CDC FEM Ch. 3 Steps 2–6, 10; Ch. 23 | E (process) |

To avoid **duplicate alerts**, one card is shown per (classification, hotel, week). If a card's numbers rise, it is updated instead of a new card being added.

### 4.4 Label facts used by MED-01 … MED-11 (one current DailyMed label per ingredient)

| Formulary item | Ingredient (US name) | Label used (SET ID · version · date) | Hypersensitivity / class terms | Other contraindications (label wording, shortened) |
|---|---|---|---|---|
| Paracetamol 500 mg / syrup | acetaminophen | Tylenol Extra Strength (OTC) · 5c4d238e-09a1-dd93-e063-6294a90a80a9 · v1 · Sep 2026 | acetaminophen | Do not use with other acetaminophen products [V]; ask a doctor: liver disease; warfarin [V] |
| Ibuprofen 400 mg | ibuprofen | Ibuprofen Tablets USP (PD-Rx) · 446e50f4-c662-4ce3-b976-033f68692689 · v22 · 10 Dec 2026 | ibuprofen; asthma/urticaria/allergic reaction after **aspirin or other NSAIDs** [V] | CABG setting [V]; ≥ 30 weeks pregnancy – avoid [S] |
| Amoxicillin/clavulanic acid 625 mg | amoxicillin; clavulanate potassium | Hikma · 52ab3500-d088-4693-acea-9b83c0843f66 · v13 · 1 Sep 2026 | amoxicillin, clavulanate, **other beta-lactams** [V] | History of cholestatic jaundice/hepatic dysfunction with amoxicillin/clavulanate [V] |
| Azithromycin 500 mg | azithromycin | Teva · f6a52c0b-45db-422e-8c22-e867a11b4439 · v23 · 7 Oct 2026 | azithromycin, erythromycin, **any macrolide or ketolide** [S] | Cholestatic jaundice/hepatic dysfunction with prior azithromycin [S]; warfarin [S] |
| Ciprofloxacin 500 mg | ciprofloxacin | Hikma · 3b3d22dc-df09-4910-8c9b-1204eeedbd68 · v28 · 6 Oct 2026 | ciprofloxacin, **other quinolones** [S] | With tizanidine – contraindicated [S] |
| Ofloxacin 0.3 % ear drops | ofloxacin | Apotex · 8db221b1-32f3-f6ca-e404-71f56a860d08 · v10 · Sep 2026 | ofloxacin, **other quinolones** [V] | – |
| Metoclopramide 10 mg | metoclopramide | Teva · e15905e0-e0f6-4c8b-ac19-59724d6c4bf0 · v15 · 31 Mar 2026 | metoclopramide [V] | Tardive dyskinesia / dystonic reaction history; GI haemorrhage, obstruction or perforation; pheochromocytoma; **epilepsy** [V] |
| Loperamide 2 mg | loperamide | PD-Rx · 3310a3c2-389a-4b27-a478-67c905789854 · v21 · 13 Nov 2026 | loperamide [V] | **Age < 2 years**; abdominal pain without diarrhoea; acute dysentery (blood in stools + high fever); acute ulcerative colitis; bacterial enterocolitis (Salmonella, Shigella, Campylobacter); pseudomembranous colitis [V] |
| Amlodipine 5 mg | amlodipine | Mylan · 180ee374-24f2-4b9c-9d54-8815f2b1dc9b · v32 · 28 Nov 2024 | amlodipine [V] | – |
| Omeprazole 20 mg | omeprazole | PD-Rx · e235ef89-3592-4ca1-8c13-d7ce84b1001c · v33 · 11 Nov 2026 | **substituted benzimidazoles** [V] | warfarin – monitor INR [S] |
| Cetirizine 10 mg | cetirizine | Zyrtec Allergy (OTC) · b165db38-b302-4220-8627-77cb07bb078c · v26 · Nov 2026 | cetirizine, **hydroxyzine** [V] | Ask a doctor: liver or kidney disease [V] |
| Diclofenac 1 % gel | diclofenac | Preferred Pharmaceuticals (OTC) · a364ccfc-4d4e-4469-810b-be2581deaa0d · v1 · Dec 2026 | allergic reaction to **any other pain reliever / fever reducer** [V] | ≥ 20 weeks pregnancy unless directed [V]; other NSAIDs – bleeding [V] |
| Diclofenac 75 mg/3 ml injection | diclofenac | **not read yet** | – | Label to be retrieved before approval |
| Silver sulfadiazine 1 % | silver sulfadiazine | Silvadene · c437213a-1cd4-445e-a39f-bbcacb9f746f · v19 · 26 Jan 2026 | silver sulfadiazine [V] | Pregnancy approaching/at term; premature infants; newborns < 2 months [V] |
| Salbutamol inhaler | albuterol | Ventolin HFA · d92c5d6b-ff10-4087-36a2-1cfc464cb967 · v30 · 2026 | albuterol / any ingredient [V] | – |
| Adrenaline 1 mg/ml | epinephrine | Hikma · 1e8ebac1-5b32-47f9-a930-86a98a24dccc · v2 · 2026 | **None** (label: "Contraindications: None") [V] | – |
| Hydrocortisone 100 mg inj. | hydrocortisone sodium succinate | Solu-Cortef · 65eefd58-b166-4d71-ade6-45c8fdf86922 · v31 · Oct 2026 | product constituents [V] | Systemic fungal infections; intrathecal use; IM in ITP; NSAIDs/aspirin – GI; warfarin [V] |
| Chlorphenamine 10 mg/ml inj. | chlorpheniramine | **Oral OTC label only** (Major · 66b918d3-5c37-4889-b981-819ced8b6147 · v26) | – | Injection label not found → MED-13 until one is found |
| Dimenhydrinate 50 mg | dimenhydrinate | Dramamine · f9302a5a-295a-4501-9332-e3f5eb387362 · v8 · Nov 2025 | – | Children < 2 unless directed [V] |
| Hyoscine butylbromide, fusidic acid, chloramphenicol eye drops, ORS, hydrocortisone 1 % cream | – | Not in DailyMed / not searched (ORS, hydrocortisone cream) | – | MED-13 |

These are **US labels**. Products sold in Egypt may differ. The doctor should confirm that each label fits the product actually in stock.

---

## 5. Existing database fields the DSS will use

| Table | Fields | Used by |
|---|---|---|
| `patients` | `date_of_birth` (age), `sex`, `allergies`, `chronic_diseases`, `current_medicines`, `patient_type` | CDS, MED |
| `vital_signs` | `temperature` (°C), `systolic`, `diastolic` (mmHg), `pulse` (/min), `respiratory_rate` (/min), `spo2` (%), `weight` (kg) | CDS-01…09 |
| `encounters` | `patient_id`, `visit_datetime`, `classification_id`, `complaint`, `diagnosis` | SUR, CDS-10 |
| `classifications` | `name` (Gastrointestinal, Respiratory, Heat-related …) | SUR |
| `prescriptions` | `medication_id`, `quantity`, `duration_days` | MED |
| `medications`, `medication_batches`, `stock_movements` | name, batch `expiry_date`, stock = sum of movements | MED-14/15 |
| `guest_stays` | `patient_id`, `hotel`, `room`, `arrival_date`, `planned_departure`, `checked_out_at` | SUR-02/04 (place, occupancy) |
| `users` | `role` | approval (DOCTOR only) |

---

## 6. Required database changes (new Flyway migrations; no applied migration is edited)

| Migration | Change | Why |
|---|---|---|
| V23 `dss_rules` | `id, code UQ, name, category (CLINICAL/MEDICATION/SURVEILLANCE), evidence_type (E/O/X), condition_type, parameters (JSON: field, operator, value, unit), recommendation, required_inputs, population, exceptions, severity, source_title, source_section, source_url, source_version, accessed_on, approval_status (PENDING/APPROVED/REJECTED), approved_by → users, approved_at, active` | Knowledge Base (section 5 of the brief) |
| V23 `dss_rules` seed | The rules in section 4, all `PENDING`, `active = false` | Nothing fires for real patients until approved |
| V24 `medication_ingredients` | `medication_id → medications, ingredient, unii` (+ `rxcui` when available) | Match by ingredient, not by name |
| V24 `medications` | `+ dailymed_setid, label_version, label_checked_on` | Each medicine linked to the label it was checked against |
| V24 `drug_label_facts` | `ingredient, fact_type (HYPERSENSITIVITY_CLASS / CONTRAINDICATION / INTERACTION / PREGNANCY / AGE), term, label_quote, setid, section, verified_verbatim` | Facts in table 4.4, each with its quote |
| V25 `vital_signs` | `+ consciousness (A/C/V/P/U), on_oxygen BOOLEAN` | NEWS2 needs both |
| V25 `encounters` | `+ pregnancy_status (NOT_PREGNANT/PREGNANT/UNKNOWN/NOT_APPLICABLE), gestation_weeks` | Pregnancy changes from visit to visit, so it belongs on the visit, not the patient |
| V26 `dss_alert_log` | `encounter_id, rule_code, shown_at, user_id, acknowledged, override_reason` | Once per visit; audit of overridden critical alerts |
| demo V907 | Demo values for the new fields + one or two test cases | Demo and tests |

---

## 7. Patient management review (findings only – nothing changed)

### 7.1 Answers

| Question | Answer (with where in the code) |
|---|---|
| Are hotel guests stored separately from clinic patients? | **Yes.** The hotel writes `guest_stays` (one row per person per stay). The clinic writes `patients`. They are linked by `guest_stays.patient_id`, which is empty until the guest uses the clinic (V20). |
| Does hotel check-in create a clinic patient? | **No.** `HotelService.checkIn` creates `guest_stays` rows and opens the room login. A person the clinic **already knows** (same passport number, else the same name + date of birth, and type GUEST) is linked at once (`RoomGuestService.findKnown`). |
| Are guests who booked distinguished from guests who never used the clinic? | **Yes.** `guest_stays.patient_id` is set only after use. Doctor and nurse lists show only stays with a patient (`StayController`). Room statistics count only those rooms. |
| What happens when a guest books in the portal? | The portal sends `X-Patient-Id` (the person chosen in the room). `CurrentUserService.requirePatientId` → `RoomGuestService.useClinic` creates the patient record from the hotel's data, or links the known one. `FollowUpService.book` then creates a `REQUESTED` booking that a nurse confirms or declines. |
| What happens with a walk-in without an appointment? | **Hotel guest:** the nurse opens the room (`RoomWalkIn.js` → `POST /api/rooms/{room}/guests/{stay}/clinic`) and picks the person. This uses the same `useClinic`, so no duplicate is made. **Not a hotel guest:** the nurse registers them by hand (`POST /api/patients`). |
| When is a patient record created? | When the person **first uses the clinic**: books, sends the intake form, or reports an emergency in the portal; or is registered as a walk-in by the nurse. Resort employees get one when the hotel registers them (type STAFF). |
| How are external patients handled? | `patient_type = NON_GUEST`, registered by hand by the nurse. They have no portal login and no stay. |
| Are returning patients recognised? | **Hotel guests: yes.** At check-in or first use, by passport number, else name + date of birth, among GUEST records (`findKnown`). Their old visits and planned follow-ups stay attached. **Other routes: see gap G1.** |
| Does checkout revoke portal access but keep history? | **Yes for rooms.** `HotelService.checkOut` / the nightly `RoomCheckOutJob` close the stays, clear the password and deactivate the room login. The `patients` record, visits and forms are kept. `canLogIn` also refuses a login after the departure day. **Employee logins: no way to close them (G4).** |
| Are records protected from room-mates sharing the room login? | **Only partly (G2).** Visit notes, diagnoses and prescriptions are never sent to the portal. But `GET /api/patients/mine` returns the **full record of every room-mate who used the clinic**: allergies, chronic diseases, current medicines and passport number. "My appointments" and "My emergency reports" also show the room-mates' items. |

### 7.2 Workflows and relationships

```
Hotel guest        users(room login) 1──* guest_stays ──0..1 patients      (patient_id NULL until first clinic use)
Registered patient patients  (+ intake_forms, encounters, follow_ups)       (any of the routes below)
Appointment pat.   portal → useClinic → patients → follow_ups(REQUESTED → UPCOMING by nurse) → encounter completes it
Walk-in patient    nurse → room look-up → useClinic → patients → encounter   (or manual registration if not in a room)
External patient   nurse → POST /api/patients (type NON_GUEST) → encounters; no portal, no stay
Resort employee    hotel → registerEmployee → patients (STAFF) + users(phone login, patient_id)
```

One person can be several of these over time (e.g. external → hotel guest next year). The design intends **one `patients` row per person**, but see G1.

### 7.3 Gaps and inconsistencies found

| # | Gap | Effect | Suggested fix (after your review) |
|---|---|---|---|
| G1 | **Manual registration has no duplicate check.** `POST /api/patients` and `Patients.js` save a new record without looking for one with the same passport or name + date of birth. Also, `findKnown` matches **only within the same type** (GUEST with GUEST, STAFF with STAFF). | An external patient who later stays at a hotel, or an employee who books a room, gets a **second medical record**. The allergies in the first record are not seen. | Look up passport / name + date of birth across **all** types before creating; offer "open the existing record". |
| G2 | **Room-mates can read each other's medical fields** through `/api/patients/mine`, plus each other's appointment reasons and emergency reports. | Two adult friends sharing a room (e.g. demo room DR-112) see each other's allergies, chronic diseases, medicines and passport number. | The portal gets only name + id of room-mates. Medical fields only for the chosen person (and for a child, the guardian). Decide whether adults in one room may see each other's appointments. |
| G3 | `patients.place_of_stay / room / arrival_date / departure_date` duplicate what `guest_stays` holds. | Two places to keep in step; the DSS will use `guest_stays` as the source. | Leave as is for now; document that `guest_stays` is authoritative. |
| G4 | **Employee logins cannot be closed.** There is no endpoint to deactivate the phone login of a resort employee who leaves. | A former employee keeps portal access. | Add "End employment" for the hotel (keeps the record). |
| G5 | `allergies` cannot distinguish "unknown" from "none" except by the word "None". | The DSS cannot tell a completed allergy check from a missing one. | Treat empty = unknown and "None" = no known allergies, and show which one it is (CDS-11 / MED-16). |

---

## 8. Implementation and testing plan

### 8.1 Phases (each phase ends with all tests green, then a copy to 99)

1. **Approval of this document.** Rules, thresholds, wording; the decisions in section 9.
2. **Knowledge Base and engine.** Migrations V23–V26, the `dss` package (KnowledgeBase, InferenceEngine, WorkingMemory, Explanation), rule-approval endpoints, unit tests for every rule.
3. **Clinical panel** on the visit page: ACVPU and oxygen fields, pregnancy fields, NEWS2 panel. The two hard-coded warnings are removed.
4. **Medication safety:** ingredient mapping for the 25 medicines, label facts, prescription safety box and critical dialog. `AllergyChecker` is replaced.
5. **Surveillance cards and chart** on Monthly Statistics. Demo data gets one realistic GI cluster in one hotel; it is synthetic.
6. **Validation run:** the scenario table below with **expected and actual** results, saved as `docs/DSS-TEST-REPORT.md`.

### 8.2 Test scenarios (synthetic patients; the expected result is fixed now, the actual result is filled in at phase 6)

| # | Scenario | Expected result |
|---|---|---|
| T1 | Adult 35 y, all vitals normal (RR 16, SpO2 98, air, SBP 120, pulse 72, Alert, 36.8 °C) | NEWS2 = 0; no warnings |
| T2 | Same, pulse **90** / **91** | 0 / sub-score 1 (boundary) |
| T3 | SpO2 **96** / **95** / **91** | 0 / 1 / 3 → CDS-02 red score at 91 |
| T4 | Temperature **38.0** / **38.1** / **39.1** | 0 / 1 / 2 |
| T5 | SBP **111** / **110** / **90**, and **220** | 0 / 1 / 3 / 3 |
| T6 | Total exactly **5** and exactly **7** | CDS-03 at 5 (High); CDS-04 at 7 (Critical dialog) |
| T7 | Respiratory rate missing | CDS-08 "not calculated – missing respiratory rate"; no score |
| T8 | Child 9 y with fever | CDS-05 "NEWS2 not used under 16"; raw vitals only |
| T9 | Pregnant 28 weeks | CDS-05; no NEWS2 |
| T10 | Chronic disease "COPD" | CDS-06 Scale 2 note; Scale 1 still used |
| T11 | Temperature typed 386 | CDS-09 plausibility warning; NEWS2 not calculated from the value |
| T12 | Allergy "penicillin", prescribe amoxicillin/clavulanic acid | MED-02 Critical (beta-lactam class) – confirmation required |
| T13 | Allergy "aspirin", prescribe ibuprofen | MED-02 Critical |
| T14 | Allergy "Ibuprofen", prescribe diclofenac gel | MED-02 (gel label: any other pain reliever) |
| T15 | Allergy empty | MED-16 "check incomplete"; no "no issues found" text |
| T16 | Paracetamol tablet + paracetamol syrup in one prescription | MED-07 duplicate acetaminophen |
| T17 | Ibuprofen + diclofenac injection | MED-08 NSAID warning |
| T18 | Current medicines "warfarin", prescribe azithromycin | MED-10 with label sentence |
| T19 | Child 1 y 6 m, loperamide | MED-03 (age < 2) High |
| T20 | Chronic disease "epilepsy", metoclopramide | MED-03 "possible match – confirm" |
| T21 | Pregnant 31 weeks, ibuprofen | MED-04 |
| T22 | Fusidic acid cream | MED-13 "label check unavailable" |
| T23 | Two medicines with no label pair | MED-12 "interaction check not performed" (not "safe") |
| T24 | Only batch expired | MED-15; prescribing blocked by stock |
| T25 | Quantity 50, stock 20 | MED-14 |
| T26 | Same visit re-evaluated 10 times while typing | Each rule shown once (no repeated alerts) |
| T27 | 4 GI episodes in hotel CB this week, baseline 0.5/week for 4 weeks | SUR-05 card "possible cluster" (experimental threshold label shown) |
| T28 | Same patient with 3 GI visits in one week | Counted as **1** episode; no card |
| T29 | 3 GI cases in **one family room** | Household note, not a hotel cluster |
| T30 | New hotel with 2 weeks of data | SUR-07 "insufficient historical data"; no card |
| T31 | Higher count but occupancy doubled (rate unchanged) | No card (rate rule) – checks false positives |
| T32 | A rule still PENDING, production data | Rule does not fire; with demo data it shows "Pending physician approval" |
| T33 | Nurse tries to approve a rule | 403 |
| T34 | Patient login calls `/api/dss/**` | 403 |

---

## 9. Limitations and decisions we need from you

1. **NICE and IFRC could not be read** (HTTP 403 to automated access). Please paste the relevant recommendations, or upload the PDFs. These are NG51 sepsis risk criteria (adults and under-16 tables), NG136 1.1–1.4 thresholds, the NG143 traffic-light table, and the IFRC 2020 heat-illness and anaphylaxis chapters. Without them, children, blood pressure and heat illness have **no clinical rules**.
2. **NEWS2 in an outpatient clinic:** RCP states that action thresholds for community settings have **not** been determined. The proposal shows the score and the RCP hospital bands as *reference*. The doctor must write the clinic's escalation pathway (CDS-03/04 wording).
3. **Pregnancy and NEWS2:** the main recommendation says "should not be used in pregnancy"; the FAQ says it can be used up to 20 weeks. Which should the clinic follow?
4. **Experimental surveillance thresholds** (14-day episode, ≥ 3 and ≥ 2× baseline, ≥ 2 rooms in 72 h): accept, change, or drop?
5. **Labels marked [S]** must be re-read verbatim before approval. The **diclofenac injection** and **chlorphenamine injection** labels are still missing.
6. **Free-text history** (allergies, chronic diseases, current medicines) can only give "possible match" results. Structured allergy and condition lists would make the checks reliable, but that is a larger change we would propose separately.
7. **Patient-management gaps G1–G5**: tell us which to fix and when. Nothing was changed.

---

## 10. Implementation status on branch `feature/rule-based-dss` (2026-12-16)

Implemented and tested for the university demonstration. **Not merged into `main`, not deployed, and no rule is approved:**
every rule is `PENDING`, so in a real (non-demo) database the DSS shows nothing to clinicians until a physician approves it.

### 10.1 Rule knowledge base (database-driven)

- 42 rules in `dss_rules` (V23): 18 clinical, 14 medication, 10 surveillance. By evidence: 20 **E** (from a retrieved source),
  3 **E+X**, 3 **X** (team's experimental thresholds, labelled as such on screen), 12 **O** (operational / data-quality,
  no medical claim), 4 **NONE** (CDS-P01 … P04: source not accessible – no logic, cannot be approved).
- Every approval, rejection and change is written to `dss_rule_history`. A change creates a new version and sets the rule
  back to `PENDING`; approving an outdated version is refused.
- Pending rules alert **only** in the demo environment (setting `DSS_DEMO_MODE=true` **and** the `DEMO_DATA` marker that
  only the demo migrations insert) and are labelled "pending physician approval". Rejected rules never alert.
- **Doctor's trial (2026-12-26):** `DSS_TRIAL_MODE=true` (default off) shows pending rules in the same labelled way without
  the demo data, so that the clinic's doctor can try them with made-up patients. It approves nothing: the doctor approves or
  rejects each rule on the rules page, and a rejected rule is silent at once. Remove the setting before real patients.

### 10.2 Code and database changes

| Migration | Change |
|---|---|
| V23 | `dss_rules`, `dss_rule_history`, `dss_environment`; seed of the 42 rules (all `PENDING`) |
| V24 | medication route / form / label fields; `medication_ingredients`; `drug_label_facts` (40 facts, VERBATIM or PARAPHRASE) |
| V25 | visit inputs: consciousness (ACVPU), on oxygen, SpO2 scale, unobtainable measures; pregnancy status and gestation weeks |
| V26 | `dss_alert_log` (audit of every alert shown or acknowledged), `dss_surveillance_signals` (14-day dedupe) |
| V27 | G1 `patient_identity_reviews` + `merged_into_id`; G2 `portal_pin_hash`; G4 `deactivated_at/by/reason`; G5 `allergy_status` |
| demo V907 | `DEMO_DATA` marker (demo databases only) |
| demo V905_9, V908 | demo only: the demo medicine list (V906) is replaced, so the V24 label data is cleared before and added again after it |

Backend package `dss`: `DssKnowledgeBase`, `DssEvaluation`, `News2`, `ClinicalDecisionService`, `MedicationSafetyService`,
`SurveillanceService`, `DssAlertLog`, `DssController`, `DssRuleController`. Existing medication checks are unchanged.

Patient management:

- **G1** duplicates: a possible duplicate returns `409 POSSIBLE_DUPLICATE` with the candidates; the nurse confirms a new
  person or the clinic decides SAME_PERSON / DIFFERENT in a review. Nothing is linked on name + date of birth alone
  (check-in links a returning guest only by passport; employees always get their own record plus a review).
- **G2** identity inside a shared room login (enforced in the backend): each person sets a personal PIN (first time with the
  date of birth and the passport / ID or phone from the hotel check-in). Reading appointments, reports and records needs a
  30-minute identity token (`X-Identity-Token`) and shows only that person and the children they are responsible for –
  never another adult. 5 wrong PINs lock the person for 15 minutes. The nurse or doctor clears a forgotten PIN after an ID
  check. Booking, the intake form and emergency reports never need the PIN. An identity token is never accepted as a login.
  The patient portal asks for the PIN (6 languages).
- **G3** `guest_stays` stays the authoritative stay record (surveillance uses it for place and household).
- **G4** the hotel deactivates a former employee's portal account; the medical record is kept; old tokens stop working.
- **G5** allergy status UNKNOWN / NO_KNOWN_ALLERGIES / DOCUMENTED – "not asked" is never treated as "no allergies".

### 10.3 Test results

Backend (JUnit 5 + MockMvc, H2): new test classes `DssRuleTests` (14), `ClinicalDecisionTests` (7),
`MedicationSafetyTests` (5), `SurveillanceTests` (9), `RoomIdentityTests` (6), `PatientIdentityTests` (3), plus updated
room / hotel / demo tests. They cover every NEWS2 band edge, incomplete and unobtainable measures, Scale 2 never automatic,
under-16 / pregnancy / recent pregnancy, red single scores, thresholds 5 and 7, repeat merging and re-alert when worse,
confirmed vs possible allergy matches, NSAIDs at 19 / 20 / 29 / 30 weeks, incomplete checks, every surveillance threshold
(household vs hotel, zero baseline, steady baseline, insufficient history, 14-day dedupe, rising cases), approval /
rejection / versioning, and identity, privacy and authorisation for G1, G2 and G4.
Full results: see 10.5.

### 10.4 Remaining limitations and rules pending physician approval

1. **All 42 rules are pending.** A physician must review and approve each rule (wording, thresholds, sources) in the
   rule screen before anything is shown for real patients.
2. **CDS-P01 … P04 have no logic**: NICE NG253 / NG254 / NG255 (sepsis) could not be retrieved (reCAPTCHA). The IFRC
   Guidelines 2025 PDF is now reachable at its direct link and could be used for CDS-P04 after the team reads it – nothing
   has been taken from it yet.
3. **NEWS2 community thresholds** are not determined by the RCP; CDS-03 / CDS-04 show the hospital bands as reference.
   The doctor must write the clinic's escalation pathway.
4. **Surveillance thresholds are experimental** (team-chosen, labelled on screen); signals mean "needs investigation".
5. **Free-text history** gives only "possible" matches; labels marked PARAPHRASE must be re-read before approval;
   two injection labels (diclofenac, chlorphenamine) are still missing.
6. **Identity**: PIN lock-out counters are kept in memory (reset on a server restart); returning guests need a passport
   for automatic linking.

### 10.5 Confirmation that existing features continue to work

Run on 2026-12-16 on the branch (work copy):

- **Backend:** 37 test classes, **237 tests, 0 failures, 0 errors** (`./mvnw test`; before the DSS work: 192 tests). The
  demo database (all demo migrations) builds and its 7 tests pass.
- **Frontend:** 45 test files, **304 tests passed**; production build compiled (`react-scripts build`).
- Behaviour that changed on purpose (approved G1 / G2): a guest is no longer linked to a clinic record on name + date of
  birth alone, and a room login reads only with the person's own PIN. The affected tests were updated to the new rules;
  everything else (login, hotel check-in / check-out, booking, visits, prescriptions and stock, emergencies, intake form,
  chatbot, interpreter, statistics) passes unchanged.

## 11. Update of 2026-12-16 (finalisation, feature/rule-based-dss)

**11.1 DSS**
- **CDS-P04 completed** (Flyway V28) from the IFRC International First Aid, Resuscitation and Education Guidelines 2025 – the
  PDF the health assistant's knowledge base was built from (Hyperthermia p. 446; Allergic reaction and anaphylaxis p. 376).
  Fires on a temperature above 40 °C (CRITICAL when consciousness is not Alert) and on "anaphylaxis" / "severe allergic
  reaction" in the visit complaint (possible match). Evidence E, source RETRIEVED, version 2, **PENDING** physician approval.
- Knowledge base now: 42 rules = 21 E, 3 E+X, 3 X, 12 O, **3 NONE** (CDS-P01…P03, NICE NG253/254/255 – not retrievable,
  stay disabled and cannot be approved). **All 42 rules remain PENDING.** No existing safety check was removed.
- The visit form now has a "Check decision support" panel (POST /api/dss/clinical and /api/dss/medication): alerts with
  severity, source, "experimental threshold" and "demo – pending physician approval" labels, and the count of rules not
  applied. It never blocks saving. Before, the DSS API had no screen.
- **Decision-support rules page** (menu "Decision-support rules", /dss-rules): every rule with evidence type, source and
  status; only the doctor approves / rejects (per version; NONE rules cannot be approved). Nurses can read it.
- **Potential outbreak detection** on the Monthly Statistics page (GET /api/dss/surveillance): signals with case count,
  checklist, "experimental threshold" label and the number of rules not applied.

- **Public demo (decision of 2026-12-16):** in the demo environment (synthetic data, `DSS_DEMO_MODE=true` + demo data)
  the decision support is shown as a normal feature – every rule works, each alert names its source, and no "pending" or
  approval wording appears; the rules page is a plain list of rules and sources. The login page says the demo uses
  made-up patients and is not for real medical use. The safeguard stays in the backend: on a real database (no demo
  data) only physician-approved rules run, and the approval page appears. No physician approval is claimed.
- **Visit form and automatic check on save (2026-12-17):**
  - The form now sends everything NEWS2 and the medicine checks use: ACVPU consciousness (Examination – "Conscious,
    oriented" sets A; "Drowsy / confused" asks for C/V/P/U), air or supplemental oxygen, SpO2 Scale 1/2, and pregnancy
    status confirmed by the doctor (the intake-form answer is shown next to it). Empty fields are sent as "not recorded";
    NEWS2 is then marked incomplete, never filled with normal values. NEWS2 bands re-checked against RCP Chart 1.
  - Decision-support cards are grouped Critical / Warning / Information (information collapsed); each shows the short
    summary and action, with the full text, rule ID, source, evidence type and approval status under "Details". Demo
    rules are tagged "demo rule". The same rule for the same subject is one card. The NEWS2 box shows the score and
    whether it is incomplete. Affected fields and prescription lines are highlighted.
  - Saving runs the backend check on exactly what is saved. Open warnings open a dialog: "Review and edit" or
    "Acknowledge warnings and continue" (a reason is required for a critical warning). The backend enforces the same
    before anything is saved or taken from stock (409 otherwise) and records rule, reason, doctor, visit and time in
    `dss_alert_log`. Mandatory fields, stock, follow-up slots and permissions are still checked as before.
  - Double saves: each visit form sends a one-time `submissionId` (V32, unique); a second request is refused.
  - Reactive (2026-12-17, later): the panel evaluates by itself when the visit opens and 0.6 s after any relevant change
    (vital signs, oxygen, consciousness, pregnancy, prescriptions; the patient's allergies, history and medicines). Only
    the newest answer is shown (late, older answers are dropped); resolved warnings disappear. The panel is collapsible;
    its header always shows the severity counts and NEWS2. A Recheck button remains; saving still runs a fresh check.
  - Demo data fix (V911): demo patients with an allergy text had status UNKNOWN, so the medicine check skipped the
    allergy; the status is now taken from the text, as V27 did for older records.

**11.2 Room login, personal PIN and privacy (G2 hardening, Flyway V29)**
- The room-based login is unchanged (one shared login per room, all guests selectable).
- The room portal's guest list no longer contains date of birth, passport / ID number or no-passport reason.
- First PIN: needs the **one-time setup code** the reception gives each guest at check-in (shown once on the check-in
  result; only a BCrypt hash is stored; cleared when used) + date of birth + passport / ID (or phone). Another adult
  in the room does not have that code.
- **Forgotten PIN = the existing Forgot-password workflow** (Flyway V30), request type `PERSONAL_PIN_RESET` next to
  `ROOM_PASSWORD_RESET` (all earlier requests; unchanged). The guest sends "Forgot your PIN?" with their date of birth and
  passport / ID; the hotel reception approves or rejects it in the same request list. Approval clears that guest's old PIN
  and sends a single-use activation code by SMS to **their own** phone (never the PIN; the room password and the other
  guests are untouched). Only the reception manages PINs and guest accounts – the doctor/nurse PIN endpoint was removed.
- The 5-tries / 15-minutes PIN lock is now stored in the database (survives a restart).
- A guest without an own phone number can also send "Forgot your PIN?": the reception approves it with the guest at the
  desk after checking the passport / ID and hands the single-use code over in person.
- Demo isolation: the demo data (db/demo, incl. setup code DEMO2468) now loads ONLY when FLYWAY_LOCATIONS names it –
  the default is the real migrations only. Seeded accounts with the well-known starting password must change it at the
  first sign-in outside the demo (V31; the demo's V910 lifts that for its own logins).
- Booking: one open appointment (requested or planned) per person and day – no duplicate same-day bookings.
- Booking and the intake form for another **adult** in a shared room need that adult's PIN (identity token). A child can be
  acted for by the family; **emergency reports never need a PIN**.

**11.3 Guest portal visit reports**
- GET /api/patients/me/visit-reports (PIN required): per completed visit the diagnosis (only once CONFIRMED by the
  doctor), prescribed medicines, the doctor's treatment and instructions and the planned follow-up. History, examination,
  vital signs and internal notes are not shown. Without a planned follow-up, "Book a follow-up" opens the normal booking.
  No e-mail.

**11.4 Tests (run in the 99 folder, 2026-12-16):** backend 37 classes / 243 tests, 0 failures, 0 errors; frontend 48
suites / 308 tests passed; production build compiled successfully. Existing features' tests all still pass.

**11.5 Remaining limitations**
- All 42 rules wait for physician approval; CDS-P01…P03 have no source text (NICE blocked) and stay disabled.
- Demo setup code DEMO2468 exists only in the synthetic demo data (db/demo V909), never in a real database.
- Without Twilio set up (demo), the PIN activation code is shown to the reception for its "Send code by SMS" button –
  with Twilio it goes privately to the guest.
- Any person in the room can still start a clinic record for someone in the room (needed so an emergency is never
  blocked); it only copies the hotel's check-in details and shows nothing.

## 12. Update of 26 December 2026 (doctor's feedback)

**12.1 Medication safety for every way of entering a medicine**
- Checked: clinic stock, catalogue and typed names; chosen, added, changed and removed medicines. All ingredients of a combination are checked.
- A name is recognised in this order: clinic stock, stored RxNav answers (V42), a live RxNav request, the active ingredient the doctor typed. If none works, the line is NOT_IDENTIFIED or UNAVAILABLE and shows "Medication safety check incomplete – doctor review required."
- Allergies are compared by ingredient and by medicine group. Example: allergy "penicillin", typed "Amoxicillin 500 mg" → RxNav gives ATC J01CA → group J01C → critical warning.
- The groups are prefixes of WHO ATC codes in `AllergyClasses`: penicillins J01C, beta-lactams J01C + J01D, cephalosporins J01DB–DE, sulfonamides, macrolides, quinolones, tetracyclines, NSAIDs / salicylates, opioids. **The grouping is not approved by a physician yet.**
- Medicines outside the stock always stay "incomplete". Since the second update (section 13.5) their openFDA label is searched as well.
- No AI model is used for any of this.

**12.2 Suggestion rules (V43)** – all 13 are **PENDING**. Each suggestion names the findings, what is missing, its limits and the source.

| Rule | When | To consider | Source |
|---|---|---|---|
| SUG-01 | Ankle injury with bone tenderness or unable to bear weight | Ankle fracture; X-ray ankle | Ottawa ankle rules |
| SUG-02 | Foot injury, same signs | Foot fracture; X-ray foot | Ottawa foot rules |
| SUG-03 | Knee injury with one of five criteria | Knee fracture; X-ray knee | Ottawa knee rule |
| SUG-04 | Other injury with signs of a fracture | Fracture; X-ray of the part | MedlinePlus |
| SUG-05 | Minor head injury in adults, high-risk criteria | Intracranial injury; CT head | Canadian CT Head Rule |
| SUG-06 | Sore throat with fever or tonsil signs | Streptococcal pharyngitis; rapid test, culture | MedlinePlus |
| SUG-07 | Pain in the right lower abdomen | Appendicitis; CBC, CRP, urinalysis, ultrasound | WSES Jerusalem guidelines 2020 |
| SUG-08 | Cough or short breath with crackles or reduced air entry | Pneumonia; chest X-ray, CBC | MedlinePlus |
| SUG-09 | Diarrhoea with blood, or persistent | Bacterial gastroenteritis; stool culture | MedlinePlus |
| SUG-10 | Chest pain | Acute coronary syndrome; ECG, troponin | NHLBI, MedlinePlus |
| SUG-11 | Pain or burning when urinating | Urinary tract infection; urinalysis | MedlinePlus |
| SUG-12 | Above 40 °C with altered consciousness | Heat stroke | MedlinePlus |
| SUG-13 | Skin signs with breathing or circulation signs | Anaphylaxis | World Allergy Organization 2020 |

Title, section, address and access date of every source are stored with the rule and shown on `/dss-rules`.

**12.3 What the doctor decides** – accept, edit or reject. The decision is stored with rule, version and doctor in `dss_suggestion_decisions`. Only an accepted entry becomes part of the visit.

**12.4 Limits**
- The rules look for words in the visit. A finding written in other words is not recognised, and "no suggestion" does not mean "no illness".
- No interaction database is connected: RxNav ended that service.
- Before use with real patients a physician must approve the 42 earlier rules, the 13 suggestion rules and the allergy groups.

**12.5 Changed since section 11** – the PIN no longer comes from the reception (11.2) and "visit reports" (11.3) were replaced by "My Prescriptions". See [CLINICAL-FEEDBACK-2026-12-26.md](CLINICAL-FEEDBACK-2026-12-26.md).

---

## 13. More diagnosis help, tests and medicine checks (26 December 2026, second update)

Everything below is **rule-based, PENDING and local**. No AI reads the doctor's text, and nothing here is clinically validated.

**13.1 Sources read for this update**

| Source | Used for | Licence | Note |
|---|---|---|---|
| WHO AWaRe antibiotic book, 2022 (https://iris.who.int/handle/10665/365237) | infections: signs, and which tests are or are not needed | CC BY-NC-SA 3.0 IGO: name the source, non-commercial use, adaptations under the same licence | The PDF was downloaded and the named pages were read. WHO is updating the book. WHO does not endorse this system. |
| MedlinePlus Medical Encyclopedia (U.S. National Library of Medicine) | illnesses that are not infections | linked and named; rules are in our own words | Patient information, not a clinical guideline: it names tests that *may* be done. |
| openFDA drug label API (https://open.fda.gov/apis/drug/label/) | medicines outside the stock | public domain (CC0) | openFDA: "Do not rely on openFDA to make decisions regarding medical care." |

Looked at and **not used**: MSF Clinical Guidelines (all rights reserved, written permission needed) and DDInter 2 (licence of the current version not confirmed).

**13.2 The 29 new rules (V45)**

| Rule | When | To consider | Source |
|---|---|---|---|
| SUG-14 | Sore throat AND at least three of: temperature above 38 °C or fever, no cough, tender lymph nodes of the neck, tonsillar exudate. | Streptococcal pharyngitis; Rapid strep A test; Throat culture (if the rapid test is negative). | WHO: Chapter 6 Pharyngitis, Centor score (p. 47, 53) |
| SUG-15 | Cough AND no crackles, reduced air entry or shortness of breath. | Acute bronchitis; no routine test. | WHO: Chapter 4 Bronchitis (p. 30-33) |
| SUG-16 | Ear pain AND (temperature 38 °C or more, fever, ear discharge OR bulging or red eardrum). | Acute otitis media; Otoscopy. | WHO: Chapter 5 Acute otitis media (p. 37-41) |
| SUG-17 | Ear pain AND (swimming or diving, itching ear, OR pain when the outer ear is pulled). | Otitis externa; Otoscopy. | MedlinePlus: Swimmer's ear (000622) – Symptoms; exams and tests |
| SUG-18 | Facial pain or pressure AND blocked nose or purulent nasal discharge. | Acute sinusitis; no routine test. | WHO: Chapter 7 Acute sinusitis (p. 66-68) |
| SUG-19 | Toothache AND (swelling, tender tooth OR fever). | Dental abscess; no routine test. | WHO: Chapter 8 Oral and dental infections (p. 75-79) |
| SUG-20 | Red eye AND (discharge, itching OR a feeling of sand in the eye), without eye pain or poor vision. | Conjunctivitis; no routine test. | WHO: Chapter 10 Conjunctivitis (p. 107, 120-121) |
| SUG-21 **(emergency)** | (Eye pain OR red eye) AND (decreased vision, sensitivity to light OR contact lenses). | Keratitis or another sight-threatening eye disease; Specialist eye examination (slit lamp). | WHO: Chapter 10 Keratitis, endophthalmitis, uveitis (p. 112-139) |
| SUG-22 | Redness of the skin AND warmth or hardening AND (swelling, pain OR tenderness). | Cellulitis / erysipelas; no routine test. | WHO: Chapter 16 Skin and soft tissue infections (p. 195-196) |
| SUG-23 | Crusts AND (blisters, pustules OR papules). | Impetigo; no routine test. | WHO: Chapter 16 Skin and soft tissue infections (p. 195-196) |
| SUG-24 | An animal or human bite. | Bite wound (infection, tetanus and rabies risk); no routine test. | WHO: Chapter 18 Wound and bite-related infections (p. 217-226) |
| SUG-25 | Diarrhoea without blood in the stool. | Acute gastroenteritis; no routine test. | WHO: Chapter 14 Acute infectious diarrhoea (p. 177-179) |
| SUG-26 | (Diarrhoea, vomiting OR heat) AND (dehydration, dry mouth, sunken eyes, little urine, dizziness OR confusion). | Dehydration; Electrolytes; Kidney function (urea, creatinine); Urinalysis. | MedlinePlus: Dehydration (000982) – Symptoms; exams and tests |
| SUG-27 | Fever for more than three days AND (headache, loss of appetite, nausea, diarrhoea OR abdominal pain). | Enteric fever (typhoid); Blood culture; Complete blood count (CBC); C-reactive protein (CRP). | WHO: Chapter 15 Enteric fever (p. 186-187) |
| SUG-28 | Flank pain or tenderness AND (temperature 38 °C or more, fever, nausea, vomiting OR burning when urinating). | Pyelonephritis (kidney infection); Urinalysis; Urine culture; Complete blood count (CBC); C-reactive protein (CRP). | WHO: Chapter 34 Upper urinary tract infection (p. 481-483) |
| SUG-29 | Flank pain AND (blood in the urine, pain spreading to the groin OR sudden severe pain). | Kidney stone; Urinalysis; Kidney function (urea, creatinine); Ultrasound kidneys. | MedlinePlus: Kidney stones (000458) – Symptoms; exams and tests |
| SUG-30 | (Frequent or urgent urination OR blood in the urine) AND (burning when urinating OR lower abdominal pain). | Urinary tract infection; Urinalysis. | WHO: Chapter 23 Lower urinary tract infection (p. 280, 285-286) |
| SUG-31 | (Urethral OR vaginal discharge) AND (burning when urinating OR lower abdominal pain). | Chlamydia, gonorrhoea or trichomoniasis; STI test (NAAT: chlamydia, gonorrhoea, trichomonas). | WHO: Chapters 19, 20, 22 (p. 231, 242, 272) |
| SUG-32 **(emergency)** | (Stiff neck, confusion OR altered level of consciousness) AND (temperature 38 °C or more, fever OR headache). | Bacterial meningitis; Blood culture; Lumbar puncture (hospital). | WHO: Chapter 26 Bacterial meningitis (p. 353-355) |
| SUG-33 | Swelling of one leg or calf AND (pain, tenderness, redness OR warmth). | Deep vein thrombosis (DVT); D-dimer; Doppler ultrasound leg. | MedlinePlus: Deep vein thrombosis (000156) – Symptoms; exams and tests |
| SUG-34 **(emergency)** | (Chest pain OR shortness of breath) AND (swollen leg, coughing blood OR fainting). | Pulmonary embolism; D-dimer; ECG; CT angiogram of the chest. | MedlinePlus: Pulmonary embolus (000132) – Symptoms; exams and tests |
| SUG-35 **(emergency)** | Weakness or numbness on one side, drooping face, speech problem OR sudden loss of vision. | Stroke; CT head; ECG. | MedlinePlus: Stroke (000726) – Symptoms; exams and tests |
| SUG-36 **(emergency)** | Lower abdominal or pelvic pain AND (vaginal bleeding, missed period OR fainting). | Ectopic pregnancy; Pregnancy test (urine); Ultrasound pelvis. | MedlinePlus: Ectopic pregnancy (000895) – Symptoms; exams and tests |
| SUG-37 | Pain or tenderness in the right upper abdomen. | Gallstones / gallbladder inflammation; Ultrasound abdomen; Liver function tests; Complete blood count (CBC); Amylase or lipase. | MedlinePlus: Gallstones (000273) – Symptoms; exams and tests |
| SUG-38 | Wheezing AND (cough, shortness of breath OR tight chest). | Asthma exacerbation; Peak flow measurement. | MedlinePlus: Asthma (000141) – Symptoms; exams and tests |
| SUG-39 | (Temperature 38 °C or more OR fever) AND a stay in a malaria area. | Malaria; Malaria rapid test / blood smear; Complete blood count (CBC). | MedlinePlus: Malaria (000621) – Symptoms; exams and tests |
| SUG-40 | Fever AND at least two of: pain behind the eyes, joint pain, muscle pain, rash, mosquito bites or a stay in a dengue area. | Dengue fever; Dengue test (PCR / antibodies); Complete blood count (CBC); Liver function tests. | MedlinePlus: Dengue fever (001374) – Symptoms; exams and tests |
| SUG-41 **(emergency)** | Diabetes (in the record or the visit) AND (shaking, sweating, hunger, confusion, drowsiness, weakness, convulsion OR palpitations). | Hypoglycaemia (low blood sugar); Blood glucose. | MedlinePlus: Low blood sugar (000386) – Symptoms; exams and tests |
| SUG-42 **(emergency)** | (Thirst OR frequent urination) AND (vomiting, abdominal pain, deep breathing, weight loss, blurred vision OR known diabetes). | High blood sugar / diabetic ketoacidosis; Blood glucose; Ketones (urine or blood); Electrolytes; Kidney function (urea, creatinine). | MedlinePlus: Diabetic ketoacidosis (000320) – Symptoms; exams and tests |

- When the source says that a test is usually **not** needed, the screen says so. This is on purpose: it avoids unnecessary tests.
- V45 also completes the limits text of SUG-06 and SUG-08 and marks SUG-05, 10, 12 and 13 as emergencies (listed first).
- Many guests have ordinary complaints that fit a rule loosely (cough, diarrhoea). A suggestion is a reminder, not a probability.

**13.3 What a rule can use now**
- The text of the visit, the recorded values, age and sex, and the chronic diseases and current medicines of the record.
- "At least n of" (Centor score: 3 of 4) and "written as absent" ("no cough"). Not written never counts as absent.
- The same test from several rules is listed once and names the other rules.

**13.4 Reading the doctor's words** – `backend/src/main/resources/dss/clinical-words.json` (133 terms, about 890 other ways to write them)
- Medical words, everyday English and Arabic (formal and Egyptian). One wrong letter in a word of six letters or more is corrected.
- Denials stay denials: "no fever", "fever: no", "مفيش حرارة", "بدون كحة".
- The screen shows how a word was read ("Read as: “vomitting” = vomiting"), so a wrong reading can be seen.
- Limits: a word that is not in the list is not understood. After "no fever, cough" the cough counts as denied too, because the sentence can mean both. **A doctor who speaks Arabic must review the list.**

**13.5 Medicines outside the stock (V46, rules MED-15 and MED-16)**
- The active ingredient (never patient data) is looked up at openFDA. Contraindications, boxed warning and interactions are stored for 90 days in `drug_label_texts`.
- MED-15: the label names another medicine of the prescription, a current medicine, or its group (for example "anticoagulants" for warfarin).
- MED-16: the label names a recorded disease, a documented allergy, or pregnancy when the patient is pregnant.
- Every warning quotes the sentence of the label with its date. It is a word search, so the check **stays "incomplete"** even without a hit.
- `DRUG_LABELS_LIVE=false` switches the requests off.

**13.6 To approve before use with real patients** – the 42 rules of section 11, 42 suggestion rules (SUG-01 to SUG-42), MED-15, MED-16, the allergy groups, the group names in `LabelSearch` and the word list.

---

## 14. Refined suggestion rules (V48, 28 December 2026)

A manual test showed an emergency warning for diabetic ketoacidosis (DKA) from frequent urination and abdominal pain alone. All rules below stay **PENDING**; section 13.2 shows their older version.

**14.1 What changed**

| Rule | Now | Source, read on 28 December 2026 |
|---|---|---|
| SUG-42 to check | Unspecific signs suggest only "High blood sugar (DKA not ruled out)" with blood glucose and ketones | ADA/EASD consensus report 2024, section 3 ([PMC11343900](https://pmc.ncbi.nlm.nih.gov/articles/PMC11343900/)) |
| SUG-42 **emergency** | Diabetes or glucose of 200 mg/dL or more AND ketones (3.0 mmol/L or 2+ in urine); OR pH below 7.3 / bicarbonate below 18; OR deep fast or fruity breath; OR known diabetes with typical symptoms | Limits: the same report; urine 2+: its summary in the [Cleveland Clinic Journal of Medicine 2025](https://www.ccjm.org/content/92/3/152) |
| SUG-32 **emergency** | Every age. Says when all four red flags are present; a non-blanching rash counts | [NICE NG240](https://www.nice.org.uk/guidance/ng240/chapter/Recommendations) 1.1.4–1.1.9, 1.2.1 |
| SUG-28 | Asks for the reasons to refer to a hospital | [NICE NG111](https://www.nice.org.uk/guidance/ng111/chapter/Recommendations) 1.1.9, 1.1.10 |
| SUG-05, 10, 12, 13, 21, 32, 34, 35, 36, 41 | A sentence that says what to do now, always visible | The source of each rule |

**Chosen by the team, not by a source:** which symptoms together make SUG-42 an emergency. The report gives laboratory criteria but no number of symptoms, so the rule is marked E+X.

**14.2 How findings are shown**
- Two ways to say the same count once: fever and temperature, confusion and ACVPU C (`dss/finding-groups.json`).
- Three lists: matching, checked and does not fit, not known yet. Nothing unknown is treated as normal. No number of signs is shown.
- Glucose, ketones, blood pH and bicarbonate are read from the text. A glucose without a unit is asked for, not guessed; a urine pH is ignored.
- Every test says what it is for (`dss/test-purposes.json`, MedlinePlus). CT, MRI and "(hospital)" tests are marked "hospital only".

**14.3 Other broad rules, looked at and left as they are** – a physician should decide
- SUG-10 (chest pain alone), SUG-41 (diabetes with only sweating or weakness): broad on purpose, because missing them is dangerous.
- SUG-27 (typhoid from several days of fever with headache or nausea): broad; asking for travel first would be better, but no source gives that limit.
- SUG-07, 15 and 25 start from one sign, but are not shown as emergencies.

**14.4 NEWS2** – the calculation is unchanged. The advice is now on the card itself. It names the hospital bands of the RCP and, apart from them, the clinic's own steps: the RCP says that thresholds for community settings "have not been determined".
