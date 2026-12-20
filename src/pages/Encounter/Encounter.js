import { useEffect, useRef, useState } from "react";
import { useSearchParams } from "react-router-dom";
import { todayISO, caseClassifications } from "../../data/mockData";
import { getPatients, getPatient } from "../../utils/patientStore";
import { addEncounter, getEncountersOnDate, nurseVitalsToForm, openNurseVitals, submitEncounter, updateEncounter } from "../../utils/encounterStore";
import { getAvailableMedications, getUsableStock, dispense, syncMedications } from "../../utils/medicationStore";
import { isBackendEnabled } from "../../utils/api";
import useClinicData from "../../utils/useClinicData";
import { addFollowUp, completeFollowUp, getFollowUp, isSlotTaken, syncFollowUps } from "../../utils/followUpStore";
import SlotSelect from "../../components/SlotSelect";
import { allergyWarning, hasAllergy, uniqueAllergies } from "../../utils/allergyCheck";
import { formatAge } from "../../utils/age";
import { getCurrentUser, isDoctor } from "../../utils/auth";
import {
  examinationOptions,
  diagnosesByClassification,
  investigationOptions,
  dispositionOptions,
  OTHER,
} from "../../data/encounterOptions";
import { EncounterIcon, AlertIcon, ClockIcon, PinIcon, ChevronDownIcon } from "../../components/Icons";
import FollowUpReach from "./FollowUpReach";
import DssPanel from "./DssPanel";
import DssConfirmDialog from "./DssConfirmDialog";
import Interpreter from "../Interpreter/Interpreter";
import VitalSignsFields, { ACVPU } from "./VitalSignsFields";
import NurseVitalsForm from "./NurseVitalsForm";
import { checkKey, clinicalAlerts, fieldFlags, incompleteMedicines, medicineFlags, runDssCheck, unresolved } from "./dss";
import { listIntakeForms } from "../../utils/intakeSelfStore";
import "./Encounter.css";

const SYMPTOMS = [
  "Headache", "Fever", "Dizziness", "Nausea", "Vomiting", "Diarrhea",
  "Abdominal pain", "Cough", "Sore throat", "Skin rash", "Injury", "Dehydration",
];
const PAIN_SYMPTOMS = ["Headache", "Abdominal pain", "Sore throat", "Injury"];
const ONSET_OPTIONS = ["Sudden", "Gradual", "Unknown"];
const DURATION_OPTIONS = ["Today", "1–3 days", "4–7 days", "More than a week", "Custom"];
const EXAM_FINDINGS = [
  "Abdominal tenderness", "Skin redness", "Swelling", "Wheezing",
  "Reduced mobility", "No abnormal findings",
];
const NO_FINDINGS = "No abnormal findings";
const NON_MED_TREATMENTS = [
  "Wound cleaning", "Wound dressing", "Bandaging", "Nebulization", "IV fluids",
  "Cold compress", "Splint application", "Rest", "Stay hydrated",
  "Avoid sun exposure", "Avoid swimming", "Avoid strenuous activity",
  "Dietary instructions", "Monitor symptoms", "Return if symptoms worsen",
];
const EXAM_SYSTEMS = [
  { key: "chest", label: "Chest" },
  { key: "heart", label: "Heart" },
  { key: "abdomen", label: "Abdomen" },
  { key: "neurology", label: "Neurology" },
];

const emptyForm = {
  symptoms: [],
  complaintExtra: "",
  onset: "",
  duration: "",
  durationCustom: "",
  painSeverity: "",
  historyExtra: "",
  classification: caseClassifications[0],
  systolic: "",
  diastolic: "",
  pulse: "",
  temperature: "",
  respiratoryRate: "",
  oxygenSaturation: "",
  weight: "",
  // NEWS2 inputs: empty = not recorded (never assumed normal)
  consciousness: "",
  oxygen: "",
  spo2Scale: "",
  pregnancyStatus: "",
  gestationWeeks: "",
  chest: "",
  chestOther: "",
  heart: "",
  heartOther: "",
  abdomen: "",
  abdomenOther: "",
  neurology: "",
  neurologyOther: "",
  local: "",
  findings: [],
  diagnosis: "",
  diagnosisOther: "",
  diagnosisStatus: "Provisional",
  investigation: "",
  investigationOther: "",
  disposition: "",
  dispositionOther: "",
  treatment: "",
  procedures: [],
  instructionsExtra: "",
  needsFollowUp: "no",
  followUpDate: "",
  followUpTime: "",
  followUpReason: "",
};

const initials = (name = "") =>
  name.split(" ").filter(Boolean).slice(0, 2).map((w) => w[0]).join("").toUpperCase();

const VITAL_FIELDS = ["systolic", "diastolic", "pulse", "temperature", "respiratoryRate", "oxygenSaturation", "weight"];
const NEWS2_FIELDS = ["consciousness", "oxygen", "spo2Scale"];
const pickVitals = (f) => Object.fromEntries([...VITAL_FIELDS, ...NEWS2_FIELDS].filter((k) => f[k] !== "").map((k) => [k, f[k]]));
const NEURO_ALERT = "Conscious, oriented, no focal deficit";
const NEURO_CONFUSED = "Drowsy / confused";
const PREGNANCY_OPTIONS = [
  ["NOT_PREGNANT", "Not pregnant"], ["PREGNANT", "Pregnant"], ["RECENTLY_PREGNANT", "Recently pregnant"],
  ["UNKNOWN", "Unknown / not asked"],
];
const PREGNANCY_QUESTION = 29; // intake form: "Are you pregnant, or could you be pregnant?"
// One id per filled-in visit form: the backend saves a form only once (double click, network retry)
const newFormId = () => `${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 10)}`;
const FLAG_NOTE = { critical: "See decision support", warning: "See decision support", missing: "Not recorded – see missing information" };
// The follow-up planned in a visit: saved on the visit (demo) or looked up by its id (database)
const plannedOf = (v) => v.plannedFollowUp || (v.plannedFollowUpId ? getFollowUp(v.plannedFollowUpId) : null);
const hasVitals = (v) => v && VITAL_FIELDS.some((k) => v[k]);

const emptyRx = { medicationId: "", quantity: "", dose: "", frequency: "", durationDays: "" };

const buildComplaint = (f) =>
  [f.symptoms.join(", "), f.complaintExtra.trim()].filter(Boolean).join(" — ");

const buildHistory = (f) => {
  const duration = f.duration === "Custom" ? f.durationCustom.trim() : f.duration;
  const showPain = f.symptoms.some((s) => PAIN_SYMPTOMS.includes(s));
  return [
    f.onset && `Onset: ${f.onset}`,
    duration && `Duration: ${duration}`,
    showPain && f.painSeverity !== "" && `Pain: ${f.painSeverity}/10`,
    f.historyExtra.trim(),
  ].filter(Boolean).join(" · ");
};

const buildExamination = (f) => {
  const parts = EXAM_SYSTEMS.map(({ key, label }) => {
    const value = f[key] === OTHER ? f[`${key}Other`].trim() : f[key];
    return value ? `${label}: ${value}` : "";
  }).filter(Boolean);
  if (f.findings.length > 0) parts.push(`Findings: ${f.findings.join(", ")}`);
  if (f.local.trim()) parts.push(`Local: ${f.local.trim()}`);
  return parts.join("; ");
};

/**
 * One part of the visit form. The arrow next to the title opens or closes it, so the doctor
 * finds the part she needs quickly. Closed parts keep what was typed in them.
 */
function Section({ title, open, onToggle, children }) {
  const id = `enc-sec-${title.replace(/[^a-z]+/gi, "-").toLowerCase()}`;
  return (
    <fieldset className={`enc-section${open ? "" : " is-closed"}`}>
      <legend>
        <button type="button" className="enc-section-toggle" aria-expanded={open} aria-controls={id} onClick={onToggle}>
          <ChevronDownIcon size={16} />
          {title}
        </button>
      </legend>
      <div className="enc-section-body" id={id} hidden={!open}>
        {children}
      </div>
    </fieldset>
  );
}

function Encounter() {
  const [searchParams] = useSearchParams();
  const [patientId, setPatientId] = useState(searchParams.get("patient") || "");
  // Opened with "Start visit" on the Follow-Ups page: this visit completes that follow-up
  const [fromFollowUpId, setFromFollowUpId] = useState(searchParams.get("followUp") || "");
  const [query, setQuery] = useState("");
  const [open, setOpen] = useState(false);
  const [symptomQuery, setSymptomQuery] = useState("");
  const [form, setForm] = useState(emptyForm);
  const [prescriptions, setPrescriptions] = useState([]);
  const [rx, setRx] = useState(emptyRx);
  const [rxError, setRxError] = useState("");
  const [, setSavedCount] = useState(0); // re-read today's list after a save
  const [message, setMessage] = useState({ text: "", type: "" });
  const [saving, setSaving] = useState(false);
  const submitting = useRef(false); // one save at a time: no double visit, prescription or stock deduction
  const formId = useRef(newFormId());
  const [dss, setDss] = useState(null); // last decision-support result
  const [confirmation, setConfirmation] = useState(null); // { result, visit, followUpData } waiting for the doctor
  const [intakePregnancy, setIntakePregnancy] = useState(null);
  const [sila, setSila] = useState("closed"); // Sila side panel: "open" | "minimized" | "closed"; the form is never touched
  const [nurseVitals, setNurseVitals] = useState(null); // the nurse's pre-visit measurement shown for the doctor's review
  useClinicData(); // backend on: draw again when patients, stock or visits arrive from the database

  const doctor = isDoctor(); // only the doctor creates encounters (role table)
  const today = todayISO();
  const patients = getPatients();
  const selectedPatient = getPatient(patientId);
  const fromFollowUp = fromFollowUpId ? getFollowUp(fromFollowUpId) : null;
  const availableMeds = getAvailableMedications();

  const matches = patients.filter((p) => {
    const q = query.trim().toLowerCase();
    if (!q) return true;
    return (
      (p.name || "").toLowerCase().includes(q) ||
      String(p.room || "").toLowerCase().includes(q) ||
      (p.nationality || "").toLowerCase().includes(q)
    );
  });

  const todaysVisits = getEncountersOnDate(today);
  const female = String(selectedPatient?.gender || "").toLowerCase() === "female";

  // Pregnancy answer of the newest intake form – the doctor confirms the status on the visit
  useEffect(() => {
    let current = true;
    setIntakePregnancy(null);
    setDss(null); // another patient: the previous result no longer applies
    setSila("closed");
    setNurseVitals(null);
    if (!patientId) return undefined;
    // Doctor: the nurse's open measurement fills the empty vital-sign fields for review (nothing the doctor typed is replaced)
    if (isDoctor() && isBackendEnabled()) {
      openNurseVitals(patientId).then((recording) => {
        if (!current || !recording) return;
        setNurseVitals(recording);
        const measured = nurseVitalsToForm(recording);
        setForm((f) => ({ ...f, ...Object.fromEntries(Object.entries(measured).filter(([k]) => f[k] === "")) }));
      }).catch(() => {});
    }
    listIntakeForms(patientId).then((forms) => {
      const form = forms.find((f) => f.answers?.[PREGNANCY_QUESTION]?.answer);
      if (current && form) setIntakePregnancy({ answer: form.answers[PREGNANCY_QUESTION].answer, date: String(form.createdAt || "").slice(0, 10) });
    });
    return () => { current = false; };
  }, [patientId]);

  const visibleSymptoms = SYMPTOMS.filter((s) =>
    s.toLowerCase().includes(symptomQuery.trim().toLowerCase())
  );
  const showPain = form.symptoms.some((s) => PAIN_SYMPTOMS.includes(s));
  const diagnosisOptions = diagnosesByClassification[form.classification] || [OTHER];

  const choosePatient = (p) => {
    setPatientId(String(p.id));
    setQuery("");
    setOpen(false);
    setMessage({ text: "", type: "" });
  };

  const clearPatient = () => {
    setPatientId("");
    setFromFollowUpId("");
    setQuery("");
    setOpen(true);
  };

  const handleSearchKey = (e) => {
    if (e.key === "Enter") {
      e.preventDefault();
      if (matches.length > 0) choosePatient(matches[0]);
    }
    if (e.key === "Escape") setOpen(false);
  };

  const handleChange = (e) => setForm({ ...form, [e.target.name]: e.target.value });

  // The neurology finding sets the NEWS2 consciousness level when it says the same thing; "drowsy / confused" needs the
  // doctor to choose C, V, P or U, so an "Alert" chosen before is cleared (never assumed).
  const handleNeurology = (e) => {
    const value = e.target.value;
    const next = { ...form, neurology: value };
    if (value === NEURO_ALERT && !form.consciousness) next.consciousness = "A";
    if (value === NEURO_CONFUSED && form.consciousness === "A") next.consciousness = "";
    setForm(next);
  };

  const toggleItem = (field, value) =>
    setForm((f) => ({
      ...f,
      [field]: f[field].includes(value)
        ? f[field].filter((x) => x !== value)
        : [...f[field], value],
    }));

  // "No abnormal findings" excludes the other findings, and vice versa
  const toggleFinding = (value) =>
    setForm((f) => {
      if (f.findings.includes(value)) {
        return { ...f, findings: f.findings.filter((x) => x !== value) };
      }
      if (value === NO_FINDINGS) return { ...f, findings: [NO_FINDINGS] };
      return { ...f, findings: [...f.findings.filter((x) => x !== NO_FINDINGS), value] };
    });

  // Diagnoses depend on the classification, so reset the diagnosis when it changes
  const handleClassification = (e) =>
    setForm({ ...form, classification: e.target.value, diagnosis: "", diagnosisOther: "" });

  // ---------- Prescription box (TA comments 7 and 9) ----------
  const rxMed = availableMeds.find((m) => String(m.id) === String(rx.medicationId));
  const rxWarning = selectedPatient && rxMed ? allergyWarning(selectedPatient.allergies, rxMed.name) : "";

  const addPrescription = () => {
    const qty = Number(rx.quantity);
    if (!rxMed) return setRxError("Choose a medicine from the inventory.");
    if (!Number.isInteger(qty) || qty < 1) return setRxError("Enter the quantity (units).");
    const alreadyPrescribed = prescriptions
      .filter((p) => String(p.medicationId) === String(rxMed.id))
      .reduce((sum, p) => sum + p.quantity, 0);
    if (qty + alreadyPrescribed > rxMed.available) {
      return setRxError(`Only ${rxMed.available} units of ${rxMed.name} in stock.`);
    }
    setPrescriptions([...prescriptions, {
      medicationId: rxMed.id, name: rxMed.name, quantity: qty, dose: rx.dose.trim(),
      frequency: rx.frequency.trim(), durationDays: rx.durationDays ? Number(rx.durationDays) : "",
      warning: rxWarning,
    }]);
    setRx(emptyRx);
    return setRxError("");
  };

  const removePrescription = (index) => setPrescriptions(prescriptions.filter((_, i) => i !== index));

  // Parts of the form the doctor closed (all open at the start)
  const [closed, setClosed] = useState(() => new Set());
  const toggleSection = (title) => setClosed((now) => {
    const next = new Set(now);
    if (next.has(title)) next.delete(title);
    else next.add(title);
    return next;
  });
  const SECTION_TITLES = ["Chief complaint", "History of present illness", "Vital signs (optional)", "Examination", "Classification & diagnosis", "Treatment & instructions", "Follow-up"];

  // A message about a missing field: open every part so the field can be seen
  const fail = (text) => {
    setClosed(new Set());
    setMessage({ text, type: "error" });
  };

  // The visit as it is now in the form (decision support and saving use the same object)
  const buildVisit = (finalDiagnosis = form.diagnosis === OTHER ? form.diagnosisOther.trim() : form.diagnosis) => ({
    patientId: selectedPatient.id,
    doctor: getCurrentUser()?.name,
    complaint: buildComplaint(form),
    history: buildHistory(form),
    vitals: pickVitals(form),
    examination: buildExamination(form),
    classification: form.classification,
    diagnosis: finalDiagnosis,
    diagnosisStatus: form.diagnosisStatus,
    investigation: form.investigation === OTHER ? form.investigationOther.trim() : form.investigation,
    disposition: form.disposition === OTHER ? form.dispositionOther.trim() : form.disposition,
    treatment: form.treatment.trim(),
    instructions: [...form.procedures, form.instructionsExtra.trim()].filter(Boolean).join(", "),
    prescriptions: prescriptions.map(({ warning, ...p }) => p),
    pregnancyStatus: female ? form.pregnancyStatus : "",
    gestationWeeks: form.gestationWeeks,
    status: "Completed",
  });
  const currentVisit = selectedPatient ? buildVisit() : null;
  // the medicine chosen in the prescription box is checked at once, before "Add medicine" (not yet prescribed)
  const selectedMed = rxMed && !prescriptions.some((p) => String(p.medicationId) === String(rxMed.id))
    ? { medicationId: rxMed.id, name: rxMed.name, selected: true } : null;
  const dssPrescriptions = selectedMed ? [...prescriptions, selectedMed] : prescriptions;
  const dssStale = Boolean(dss && currentVisit && dss.key !== checkKey(currentVisit, dssPrescriptions)
    && dss.key !== checkKey(currentVisit, prescriptions)); // the check at saving leaves the selected medicine out
  const flags = dss && !dssStale ? fieldFlags(dss) : {};
  const medFlags = dss && !dssStale ? medicineFlags(dss) : {};
  // what decision support says about the medicine selected in the prescription box (shown right under the box)
  const selectedFinding = selectedMed && dss && !dssStale
    ? clinicalAlerts(dss).find((a) => a.subject === selectedMed.name && ["CRITICAL", "HIGH", "WARNING"].includes(a.severity)) : null;
  const selectedIncomplete = selectedMed && dss && !dssStale
    ? incompleteMedicines(dss).find((m) => m.name === selectedMed.name) : null;
  const flagClass = (field) => (flags[field] ? `enc-flag is-${flags[field]}` : undefined);
  const flagNote = (field) => flags[field] && <small className={`enc-flag-note is-${flags[field]}`}>{FLAG_NOTE[flags[field]]}</small>;

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (!doctor) return fail("Only the doctor can save a visit.");
    if (!selectedPatient) return fail("Please select a patient first.");
    // A medicine chosen in the list but not added is NOT prescribed – never save it silently without it
    if (selectedMed) {
      return fail(`${selectedMed.name} is chosen but not added to the prescription. Press "Add medicine" (or clear the choice) before saving.`);
    }
    const complaint = buildComplaint(form);
    if (!complaint) return fail("Select at least one symptom or describe the complaint.");
    if (!form.classification) return fail("Choose the case classification.");
    const finalDiagnosis = form.diagnosis === OTHER ? form.diagnosisOther.trim() : form.diagnosis;
    if (!finalDiagnosis) return fail("Choose or describe the diagnosis.");

    const followUp = form.needsFollowUp === "yes";
    if (followUp) {
      if (!form.followUpDate || !form.followUpTime || !form.followUpReason.trim()) {
        return fail("Follow-up: enter the date, time and reason.");
      }
      if (isSlotTaken(form.followUpDate, form.followUpTime)) {
        return fail(`The follow-up time ${form.followUpDate} ${form.followUpTime} is already booked. Choose another time.`);
      }
    }
    // Check the whole prescription first, so that nothing is taken from stock if one line fails
    for (const p of prescriptions) {
      const total = prescriptions.filter((x) => x.medicationId === p.medicationId).reduce((s2, x) => s2 + x.quantity, 0);
      if (total > getUsableStock(p.medicationId)) return fail(`Not enough ${p.name} in stock any more.`);
    }

    const user = getCurrentUser();
    const visit = buildVisit(finalDiagnosis);

    if (isBackendEnabled()) {
      if (submitting.current) return undefined;
      const followUpData = followUp ? { date: form.followUpDate, time: form.followUpTime, reason: form.followUpReason.trim() } : null;
      // Decision support on exactly what is saved, before saving; warnings -> the doctor reviews or acknowledges
      submitting.current = true;
      setSaving(true);
      let result;
      try {
        result = await runDssCheck(visit, prescriptions);
      } catch (error) {
        submitting.current = false;
        setSaving(false);
        return fail(`Decision support could not check the visit: ${error.message}`);
      }
      setDss(result);
      if (unresolved(result).length > 0 || incompleteMedicines(result).length > 0) {
        submitting.current = false;
        setSaving(false);
        return setConfirmation({ result, visit, followUpData });
      }
      return saveToBackend(visit, followUpData, []);
    } else {
      // Demo mode (no backend): the same steps, one after the other, in this browser
      const encounter = addEncounter(visit);

      // Prescribing reduces the stock (earliest-expiring batch first) – TA comment 7
      prescriptions.forEach((p) => dispense(p.medicationId, p.quantity, { user: user?.name, encounterId: encounter.id }));

      const links = {};
      if (followUp) {
        // Saved ONCE, in the shared follow-up list (TA comment 5)
        const result = addFollowUp({
          patientId: selectedPatient.id, date: form.followUpDate, time: form.followUpTime,
          reason: form.followUpReason, source: "ENCOUNTER", encounterId: encounter.id,
        });
        if (result.ok) links.plannedFollowUp = { id: result.followUp.id, date: form.followUpDate, time: form.followUpTime, reason: form.followUpReason.trim() };
      }
      if (fromFollowUp) {
        completeFollowUp(fromFollowUp.id, encounter.id);
        links.followUpId = fromFollowUp.id;
      }
      if (Object.keys(links).length) updateEncounter(encounter.id, links);
    }

    return finishSave(followUp);
  };

  // ONE request: visit + stock + planned follow-up + completed follow-up + acknowledged warnings, all or nothing
  const saveToBackend = async (visit, followUpData, acknowledgedAlerts) => {
    if (submitting.current) return undefined;
    submitting.current = true;
    setSaving(true);
    try {
      await submitEncounter(visit, { followUp: followUpData, fromFollowUpId: fromFollowUp?.id, acknowledgedAlerts,
        submissionId: formId.current, nurseVitalSignsId: nurseVitals?.id ?? null });
      formId.current = newFormId();
      await Promise.all([syncMedications(), syncFollowUps("staff")]);
    } catch (error) {
      submitting.current = false;
      setSaving(false);
      return fail(error.message);
    }
    submitting.current = false;
    setSaving(false);
    return finishSave(Boolean(followUpData));
  };

  const finishSave = (followUp) => {
    setForm(emptyForm);
    setPrescriptions([]);
    setRx(emptyRx);
    setFromFollowUpId("");
    setSymptomQuery("");
    setDss(null);
    setNurseVitals(null);
    setSavedCount((n) => n + 1);
    return setMessage({
      text: `Visit saved${prescriptions.length ? " – stock updated" : ""}${followUp ? " – follow-up planned" : ""}${fromFollowUp ? " – follow-up completed" : ""}.`,
      type: "success",
    });
  };

  // The doctor decides not to use the nurse's measurement: its values leave the form and it is not linked
  const dropNurseVitals = () => {
    const measured = nurseVitalsToForm(nurseVitals);
    setForm((f) => ({ ...f, ...Object.fromEntries(Object.keys(measured).filter((k) => f[k] === measured[k]).map((k) => [k, ""])) }));
    setNurseVitals(null);
  };

  const reviewWarnings = () => {
    setConfirmation(null);
    setClosed(new Set());
    setMessage({ text: "Review the highlighted fields and the decision-support cards, then save again.", type: "error" });
  };

  const acknowledgeAndSave = (acknowledgedAlerts) => {
    const { visit, followUpData } = confirmation;
    setConfirmation(null);
    return saveToBackend(visit, followUpData, acknowledgedAlerts);
  };

  return (
    <div className="enc-page">
      {/* Sila beside the visit: minimizing keeps the conversation; closing or minimizing never touches the form */}
      {selectedPatient && sila !== "closed" && (
        <aside className="enc-sila" aria-label="Sila interpreter" hidden={sila === "minimized"}>
          <div className="enc-sila-head">
            <strong>Sila · interpreter</strong>
            <button type="button" className="btn btn-outline btn-sm" onClick={() => setSila("minimized")}>Minimize</button>
            <button type="button" className="btn btn-outline btn-sm" onClick={() => setSila("closed")}>Close</button>
          </div>
          <Interpreter key={selectedPatient.id} patientId={selectedPatient.id} embedded />
        </aside>
      )}
      <section className="enc-head">
        <h2>Visits</h2>
        <p>{doctor ? "Record complaint, history, examination, diagnosis and treatment."
          : "Record vital signs before the doctor's visit. The doctor reviews them in the visit."}</p>
      </section>

      <section className="enc-layout">
        {/* ---------- Form ---------- */}
        <form className="card enc-panel enc-form" onSubmit={handleSubmit}>
          <header className="enc-panel-head">
            <h3><EncounterIcon size={18} /> New visit</h3>
          </header>

          {/* ---------- Patient bar (stays visible while scrolling) ---------- */}
          <div className="enc-patient-bar">
            <div className="enc-field">
              <span className="enc-label">Patient</span>

              {selectedPatient ? (
                <div className="enc-selected">
                  <span className="enc-avatar">{initials(selectedPatient.name)}</span>
                  <div className="enc-selected-main">
                    <strong>{selectedPatient.name}</strong>
                    <span>
                      {formatAge(selectedPatient.dateOfBirth)} · Room {selectedPatient.room} · {selectedPatient.nationality}
                    </span>
                  </div>
                  <button type="button" className="btn btn-outline" aria-expanded={sila === "open"}
                          onClick={() => setSila(sila === "open" ? "minimized" : "open")}
                          title="Sila, the medical interpreter, beside the visit (the form stays as it is)">
                    Sila
                  </button>
                  <button type="button" className="btn btn-outline" onClick={clearPatient}>
                    Change
                  </button>
                </div>
              ) : (
                <div className="enc-picker">
                  <input
                    type="text"
                    placeholder="Search by name, room or nationality..."
                    value={query}
                    onChange={(e) => { setQuery(e.target.value); setOpen(true); }}
                    onFocus={() => setOpen(true)}
                    onBlur={() => setOpen(false)}
                    onKeyDown={handleSearchKey}
                    autoComplete="off"
                  />
                  {open && (
                    <ul className="enc-dropdown">
                      {matches.length === 0 ? (
                        <li className="enc-dropdown-empty">No patients found.</li>
                      ) : (
                        matches.map((p) => (
                          <li key={p.id}>
                            <button
                              type="button"
                              className="enc-option"
                              onMouseDown={(e) => { e.preventDefault(); choosePatient(p); }}
                            >
                              <span className="enc-avatar sm">{initials(p.name)}</span>
                              <span className="enc-option-main">
                                <strong>{p.name}</strong>
                                <span>Room {p.room} · {p.nationality}</span>
                              </span>
                              {hasAllergy(p.allergies) && <span className="enc-option-dot" title="Has allergies" />}
                            </button>
                          </li>
                        ))
                      )}
                    </ul>
                  )}
                </div>
              )}
            </div>

            {fromFollowUp && (
              <p className="enc-followup-link">
                Follow-up visit: {fromFollowUp.reason} ({fromFollowUp.date} {fromFollowUp.time}).
                Saving this visit marks the follow-up as completed.
              </p>
            )}

            {selectedPatient && hasAllergy(selectedPatient.allergies) && (
              <div className="enc-alert">
                <AlertIcon size={18} />
                <div>
                  <strong>Allergies</strong>
                  <span>{uniqueAllergies(selectedPatient.allergies)}</span>
                </div>
              </div>
            )}
          </div>

          {!doctor ? (
            selectedPatient ? <NurseVitalsForm key={selectedPatient.id} patient={selectedPatient} />
              : <p className="enc-note">Choose the patient to record vital signs.</p>
          ) : (<>
          <div className="enc-sections-bar">
            <button type="button" className="enc-link" onClick={() => setClosed(new Set())}>Open all</button>
            <button type="button" className="enc-link" onClick={() => setClosed(new Set(SECTION_TITLES))}>Close all</button>
          </div>

          {/* ---------- 1. Chief complaint ---------- */}
          <Section title="Chief complaint" open={!closed.has("Chief complaint")} onToggle={() => toggleSection("Chief complaint")}>
            <input
              type="search"
              placeholder="Search symptoms..."
              aria-label="Search symptoms"
              value={symptomQuery}
              onChange={(e) => setSymptomQuery(e.target.value)}
            />
            <div className="enc-chips">
              {visibleSymptoms.length === 0 && (
                <span className="enc-hint">No matching symptom. Use the box below.</span>
              )}
              {visibleSymptoms.map((s) => (
                <button
                  key={s}
                  type="button"
                  className={`enc-chip${form.symptoms.includes(s) ? " active" : ""}`}
                  aria-pressed={form.symptoms.includes(s)}
                  onClick={() => toggleItem("symptoms", s)}
                >
                  {s}
                </button>
              ))}
            </div>
            <label>
              Additional complaints (optional)
              <input name="complaintExtra" value={form.complaintExtra} onChange={handleChange} />
            </label>
          </Section>

          {/* ---------- 2. History ---------- */}
          <Section title="History of present illness" open={!closed.has("History of present illness")} onToggle={() => toggleSection("History of present illness")}>
            <div className="enc-grid enc-grid-2">
              <label>
                Onset
                <select name="onset" value={form.onset} onChange={handleChange}>
                  <option value="">Select…</option>
                  {ONSET_OPTIONS.map((o) => <option key={o} value={o}>{o}</option>)}
                </select>
              </label>
              <label>
                Duration
                <select name="duration" value={form.duration} onChange={handleChange}>
                  <option value="">Select…</option>
                  {DURATION_OPTIONS.map((o) => <option key={o} value={o}>{o}</option>)}
                </select>
              </label>
              {form.duration === "Custom" && (
                <label className="enc-span-all">
                  Custom duration
                  <input name="durationCustom" placeholder="e.g. 10 days"
                         value={form.durationCustom} onChange={handleChange} />
                </label>
              )}
            </div>

            {showPain && (
              <label>
                Pain severity:{" "}
                {form.painSeverity === "" ? "not set" : `${form.painSeverity}/10`}
                <input type="range" name="painSeverity" min="0" max="10" step="1"
                       value={form.painSeverity === "" ? 0 : form.painSeverity}
                       onChange={handleChange} />
                {form.painSeverity !== "" && (
                  <button type="button" className="enc-link"
                          onClick={() => setForm({ ...form, painSeverity: "" })}>
                    Clear
                  </button>
                )}
              </label>
            )}

            <label>
              Additional history (optional)
              <textarea name="historyExtra" value={form.historyExtra} onChange={handleChange} />
            </label>

            {female && (
              <div className="enc-grid enc-grid-2">
                <label className={flagClass("pregnancyStatus")}>
                  Pregnancy status (confirmed by the doctor)
                  <select name="pregnancyStatus" value={form.pregnancyStatus} onChange={handleChange}>
                    <option value="">Not recorded</option>
                    {PREGNANCY_OPTIONS.map(([v, text]) => <option key={v} value={v}>{text}</option>)}
                  </select>
                  {intakePregnancy && (
                    <small className="enc-hint">
                      Intake form{intakePregnancy.date ? ` (${intakePregnancy.date})` : ""}: "Pregnant, or could be pregnant?" –{" "}
                      {intakePregnancy.answer === "YES" ? "yes" : intakePregnancy.answer === "NO" ? "no" : intakePregnancy.answer.toLowerCase()}
                    </small>
                  )}
                  {flagNote("pregnancyStatus")}
                </label>
                {form.pregnancyStatus === "PREGNANT" && (
                  <label>
                    Weeks of pregnancy (optional)
                    <input type="number" name="gestationWeeks" min="1" max="45"
                           value={form.gestationWeeks} onChange={handleChange} />
                  </label>
                )}
              </div>
            )}
          </Section>

          {/* ---------- Vital signs ---------- */}
          <Section title="Vital signs (optional)" open={!closed.has("Vital signs (optional)")} onToggle={() => toggleSection("Vital signs (optional)")}>
            {nurseVitals && (
              <div className="enc-nurse-handover" role="note">
                <span>
                  Measured by {nurseVitals.recordedBy} at {String(nurseVitals.recordedAt).slice(11, 16)} before the visit –
                  review and correct them; saving the visit confirms them.
                </span>
                <button type="button" className="enc-link" onClick={dropNurseVitals}>Don't use</button>
              </div>
            )}
            <VitalSignsFields form={form} onChange={handleChange} interpret flagClass={flagClass} flagNote={flagNote} />
          </Section>

          {/* ---------- 3. Examination ---------- */}
          <Section title="Examination" open={!closed.has("Examination")} onToggle={() => toggleSection("Examination")}>
            <div className="enc-grid enc-grid-2">
              {EXAM_SYSTEMS.map(({ key, label }) => (
                <div key={key} className="enc-exam-item">
                  <label>
                    {label}
                    <select name={key} value={form[key]} onChange={key === "neurology" ? handleNeurology : handleChange}>
                      <option value="">Select…</option>
                      {examinationOptions[key].map((o) => (
                        <option key={o} value={o}>{o}</option>
                      ))}
                    </select>
                  </label>
                  {form[key] === OTHER && (
                    <input
                      name={`${key}Other`}
                      placeholder="Describe"
                      aria-label={`${label} - other`}
                      value={form[`${key}Other`]}
                      onChange={handleChange}
                    />
                  )}
                </div>
              ))}
            </div>

            <label className={flagClass("consciousness")}>
              Level of consciousness (ACVPU – used by NEWS2)
              <select name="consciousness" value={form.consciousness} onChange={handleChange}>
                <option value="">Not recorded</option>
                {ACVPU.map(([v, text]) => <option key={v} value={v}>{text}</option>)}
              </select>
              {form.neurology === NEURO_CONFUSED && !form.consciousness && (
                <small className="enc-hint">Neurology says drowsy / confused – choose C, V, P or U.</small>
              )}
              {flagNote("consciousness")}
            </label>

            <span className="enc-label">Findings</span>
            <div className="enc-chips">
              {EXAM_FINDINGS.map((f) => (
                <button
                  key={f}
                  type="button"
                  className={`enc-chip${form.findings.includes(f) ? " active" : ""}`}
                  aria-pressed={form.findings.includes(f)}
                  onClick={() => toggleFinding(f)}
                >
                  {f}
                </button>
              ))}
            </div>

            <label>
              Local / additional findings (optional)
              <input name="local" placeholder="Local examination findings"
                     value={form.local} onChange={handleChange} />
            </label>
          </Section>

          {/* ---------- 4. Classification & diagnosis ---------- */}
          <Section title="Classification & diagnosis" open={!closed.has("Classification & diagnosis")} onToggle={() => toggleSection("Classification & diagnosis")}>

            <label>
              Classification
              <select name="classification" value={form.classification} onChange={handleClassification}>
                {caseClassifications.map((c) => (
                  <option key={c} value={c}>{c}</option>
                ))}
              </select>
            </label>

            <div className="enc-grid enc-grid-2">
              <label>
                Diagnosis
                <select name="diagnosis" value={form.diagnosis} onChange={handleChange} required>
                  <option value="">Select…</option>
                  {diagnosisOptions.map((d) => (
                    <option key={d} value={d}>{d}</option>
                  ))}
                </select>
              </label>
              <label>
                Diagnosis status
                <select name="diagnosisStatus" value={form.diagnosisStatus} onChange={handleChange}>
                  <option value="Provisional">Provisional</option>
                  <option value="Confirmed">Confirmed</option>
                </select>
              </label>
            </div>
            {form.diagnosis === OTHER && (
              <input
                name="diagnosisOther"
                placeholder="Describe the diagnosis"
                aria-label="Diagnosis - other"
                value={form.diagnosisOther}
                onChange={handleChange}
                required
              />
            )}
          </Section>

          {/* ---------- 5. Treatment ---------- */}
          <Section title="Treatment & instructions" open={!closed.has("Treatment & instructions")} onToggle={() => toggleSection("Treatment & instructions")}>

            <div className="enc-grid enc-grid-2">
              <label>
                Investigations
                <select name="investigation" value={form.investigation} onChange={handleChange}>
                  <option value="">Select…</option>
                  {investigationOptions.map((o) => (
                    <option key={o} value={o}>{o}</option>
                  ))}
                </select>
                {form.investigation === OTHER && (
                  <input name="investigationOther" placeholder="Write it here" aria-label="Investigations - other"
                         value={form.investigationOther} onChange={handleChange} />
                )}
              </label>
              <label>
                Management
                <select name="disposition" value={form.disposition} onChange={handleChange}>
                  <option value="">Select…</option>
                  {dispositionOptions.map((o) => (
                    <option key={o} value={o}>{o}</option>
                  ))}
                </select>
                {form.disposition === OTHER && (
                  <input name="dispositionOther" placeholder="Write it here" aria-label="Management - other"
                         value={form.dispositionOther} onChange={handleChange} />
                )}
              </label>
            </div>

            {/* ---------- Prescription box: linked to the medication inventory ---------- */}
            <div className="enc-rx">
              <span className="enc-label">Prescription (from the clinic stock)</span>
              <div className="enc-grid enc-rx-grid">
                <label>
                  Medicine
                  <select value={rx.medicationId} onChange={(e) => setRx({ ...rx, medicationId: e.target.value })}>
                    <option value="">Select…</option>
                    {availableMeds.map((m) => (
                      <option key={m.id} value={m.id}>{m.name} ({m.available} left)</option>
                    ))}
                  </select>
                </label>
                <label>
                  Quantity (units)
                  <input type="number" min="1" value={rx.quantity} onChange={(e) => setRx({ ...rx, quantity: e.target.value })} />
                </label>
                <label>
                  Dose
                  <input placeholder="e.g. 500 mg" value={rx.dose} onChange={(e) => setRx({ ...rx, dose: e.target.value })} />
                </label>
                <label>
                  Frequency
                  <input placeholder="e.g. 3x daily" value={rx.frequency} onChange={(e) => setRx({ ...rx, frequency: e.target.value })} />
                </label>
                <label>
                  Days
                  <input type="number" min="1" value={rx.durationDays} onChange={(e) => setRx({ ...rx, durationDays: e.target.value })} />
                </label>
                <button type="button" className="btn btn-outline enc-rx-add" onClick={addPrescription}>
                  Add medicine
                </button>
              </div>
              {rxWarning && <p className="enc-warn enc-rx-warning" role="alert">⚠ {rxWarning}</p>}
              {selectedFinding && (
                <p className={`enc-warn enc-rx-warning${selectedFinding.severity === "CRITICAL" ? " is-critical" : ""}`} role="alert">
                  ⚠ Decision support: {selectedFinding.title} – see the details below before adding it.
                </p>
              )}
              {!selectedFinding && selectedIncomplete && (
                <p className="enc-hint enc-rx-warning">
                  Medicine check not complete for {selectedIncomplete.name}.{selectedIncomplete.allergyNote && ` ${selectedIncomplete.allergyNote}`}
                </p>
              )}
              {selectedMed && (
                <p className="enc-hint enc-rx-pending">Not prescribed yet – press <strong>Add medicine</strong> to add {selectedMed.name} to the prescription.</p>
              )}
              {rxError && <p className="enc-message error">{rxError}</p>}

              {prescriptions.length > 0 && (
                <ul className="enc-rx-list">
                  {prescriptions.map((p, i) => (
                    <li key={`${p.medicationId}-${i}`}>
                      <strong>{p.name}</strong> × {p.quantity}
                      {p.dose && <> · {p.dose}</>}{p.frequency && <> · {p.frequency}</>}
                      {p.durationDays && <> · {p.durationDays} days</>}
                      {p.warning && <span className="badge badge-danger">Allergy warning</span>}
                      {medFlags[p.name] && (
                        <span className={`badge ${medFlags[p.name] === "CRITICAL" ? "badge-danger" : "badge-warning"}`}>See decision support</span>
                      )}
                      <button type="button" className="enc-link" onClick={() => removePrescription(i)}>Remove</button>
                    </li>
                  ))}
                </ul>
              )}
            </div>

            <label>
              Other treatment notes (optional)
              <textarea name="treatment" value={form.treatment} onChange={handleChange} />
            </label>

            <span className="enc-label">Non-medication treatment & patient instructions</span>
            <div className="enc-chips">
              {NON_MED_TREATMENTS.map((t) => (
                <button
                  key={t}
                  type="button"
                  className={`enc-chip${form.procedures.includes(t) ? " active" : ""}`}
                  aria-pressed={form.procedures.includes(t)}
                  onClick={() => toggleItem("procedures", t)}
                >
                  {t}
                </button>
              ))}
            </div>

            <label>
              Additional instructions (optional)
              <textarea name="instructionsExtra" value={form.instructionsExtra} onChange={handleChange} />
            </label>
          </Section>

          {/* ---------- 6. Follow-up ---------- */}
          <Section title="Follow-up" open={!closed.has("Follow-up")} onToggle={() => toggleSection("Follow-up")}>
            <span className="enc-label">Does the patient require a follow-up?</span>
            <div className="enc-radios">
              <label className="enc-radio">
                <input type="radio" name="needsFollowUp" value="yes"
                       checked={form.needsFollowUp === "yes"} onChange={handleChange} />
                Yes
              </label>
              <label className="enc-radio">
                <input type="radio" name="needsFollowUp" value="no"
                       checked={form.needsFollowUp === "no"} onChange={handleChange} />
                No
              </label>
            </div>

            {form.needsFollowUp === "yes" && (
              <>
                <div className="enc-grid enc-grid-2">
                  <label>
                    Follow-up date
                    <input type="date" name="followUpDate" value={form.followUpDate}
                           onChange={handleChange} required />
                  </label>
                  <label>
                    Follow-up time
                    <SlotSelect name="followUpTime" date={form.followUpDate} value={form.followUpTime}
                                onChange={(time) => setForm((f) => ({ ...f, followUpTime: time }))} />
                  </label>
                </div>
                <label>
                  Reason for follow-up
                  <input name="followUpReason" value={form.followUpReason} onChange={handleChange} />
                </label>
                <FollowUpReach patient={selectedPatient} date={form.followUpDate} />
              </>
            )}
          </Section>

          <DssPanel visit={currentVisit} prescriptions={dssPrescriptions} result={dss} onResult={setDss} stale={dssStale}
                    context={selectedPatient ? [selectedPatient.allergies, selectedPatient.chronicDiseases, selectedPatient.currentMedicines].join("|") : ""} />
          {confirmation && (
            <DssConfirmDialog result={confirmation.result} onReview={reviewWarnings} onConfirm={acknowledgeAndSave} />
          )}
          <button type="submit" className="btn btn-primary" disabled={saving}>{saving ? "Saving…" : "Save visit"}</button>
          {message.text && <p className={`enc-message ${message.type}`}>{message.text}</p>}
          </>)}
        </form>

        {/* ---------- Today's visits ---------- */}
        <article className="card enc-panel">
          <header className="enc-panel-head">
            <h3><ClockIcon size={18} /> Today's visits</h3>
            <span className="badge badge-muted">{todaysVisits.length}</span>
          </header>

          {todaysVisits.length === 0 ? (
            <p className="enc-empty">No visits today.</p>
          ) : (
            <ul className="enc-list">
              {todaysVisits.map((v) => {
                const p = getPatient(v.patientId);
                return (
                  <li key={v.id} className="enc-row">
                    <div className="enc-row-main">
                      <strong>{p?.name || "Unknown patient"}</strong>
                      <span className="enc-meta">
                        <PinIcon size={13} /> Room {p?.room} · {v.time}
                      </span>
                      <span className="enc-complaint">{v.complaint}</span>
                      {(v.history || hasVitals(v.vitals) || v.prescriptions?.length > 0) && (
                        <div className="enc-details">
                          {v.history && <p><b>History:</b> {v.history}</p>}
                          {hasVitals(v.vitals) && (
                            <p>
                              <b>Vitals:</b>{" "}
                              {(v.vitals.systolic || v.vitals.diastolic) && <>BP {v.vitals.systolic || "?"}/{v.vitals.diastolic || "?"}</>}
                              {v.vitals.pulse && <> · Pulse {v.vitals.pulse}</>}
                              {v.vitals.temperature && <> · Temp {v.vitals.temperature}°C</>}
                              {v.vitals.respiratoryRate && <> · RR {v.vitals.respiratoryRate}</>}
                              {v.vitals.oxygenSaturation && <> · SpO₂ {v.vitals.oxygenSaturation}%</>}
                              {v.vitals.weight && <> · Weight {v.vitals.weight} kg</>}
                            </p>
                          )}
                          {v.examination && <p><b>Examination:</b> {v.examination}</p>}
                          <p>
                            <b>Diagnosis:</b> {v.diagnosis}
                            {v.diagnosisStatus && <> ({v.diagnosisStatus})</>}
                          </p>
                          {v.investigation && <p><b>Investigations:</b> {v.investigation}</p>}
                          {v.disposition && <p><b>Management:</b> {v.disposition}</p>}
                          {v.prescriptions?.length > 0 && (
                            <p>
                              <b>Prescription:</b>{" "}
                              {v.prescriptions.map((p) => `${p.name} × ${p.quantity}${p.dose ? ` (${p.dose}${p.frequency ? `, ${p.frequency}` : ""})` : ""}`).join("; ")}
                            </p>
                          )}
                          {v.treatment && <p><b>Treatment:</b> {v.treatment}</p>}
                          {v.instructions && <p><b>Instructions:</b> {v.instructions}</p>}
                          {plannedOf(v) && (
                            <p>
                              <b>Follow-up:</b> {plannedOf(v).date} at {plannedOf(v).time}
                              {plannedOf(v).reason && <> — {plannedOf(v).reason}</>}
                            </p>
                          )}
                        </div>
                      )}
                    </div>
                    <span className="badge badge-muted">{v.classification}</span>
                  </li>
                );
              })}
            </ul>
          )}
        </article>
      </section>
    </div>
  );
}

export default Encounter;