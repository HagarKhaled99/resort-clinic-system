import { useCallback, useEffect, useRef, useState } from "react";
import { useSearchParams } from "react-router-dom";
import { todayISO, caseClassifications } from "../../data/mockData";
import { getPatients, getPatient } from "../../utils/patientStore";
import {
  addEncounter, correctEncounter, getEncountersOnDate, loadEncounter, nurseVitalsToForm, openNurseVitals, submitEncounter, updateEncounter,
} from "../../utils/encounterStore";
import { getAvailableMedications, getUsableStock, settleVisitStock, syncMedications } from "../../utils/medicationStore";
import { apiFetch, isBackendEnabled } from "../../utils/api";
import useClinicData from "../../utils/useClinicData";
import { useSlow } from "../../utils/serverWake";
import { addFollowUp, completeFollowUp, getFollowUp, isSlotTaken, syncFollowUps } from "../../utils/followUpStore";
import SlotSelect from "../../components/SlotSelect";
import { allergyWarning, hasAllergy, uniqueAllergies } from "../../utils/allergyCheck";
import { formatAge } from "../../utils/age";
import { measurementsMessage, plannedDayMessage } from "../../utils/plausible";
import { getCurrentUser, isDoctor } from "../../utils/auth";
import {
  examinationOptions,
  diagnosesByClassification,
  dispositionOptions,
  REFUSALS,
  OTHER,
} from "../../data/encounterOptions";
import { EncounterIcon, PrinterIcon, AlertIcon, ClockIcon, PinIcon, ChevronDownIcon } from "../../components/Icons";
import FollowUpReach from "./FollowUpReach";
import DssPanel from "./DssPanel";
import DssConfirmDialog from "./DssConfirmDialog";
import Interpreter from "../Interpreter/Interpreter";
import VitalSignsFields, { ACVPU } from "./VitalSignsFields";
import NurseVitalsForm from "./NurseVitalsForm";
import ChipPicker from "./ChipPicker";
import InvestigationPicker from "./InvestigationPicker";
import PrescriptionEditor, { emptyRx, isStarted, newKey } from "./PrescriptionEditor";
import PrescriptionDialog from "./PrescriptionDialog";
import RefusalForm from "./RefusalForm";
import SuggestionPanel from "./SuggestionPanel";
import { checkKey, demoCheck, fieldFlags, incompleteMedicines, runDssCheck, unresolved } from "./dss";
import { encounterToApi } from "../../utils/encounterStore";
import { keepOption, storedOptions } from "../../utils/clinicalOptions";
import {
  DURATION_OPTIONS, EXAM_SYSTEMS, NEWS2_FIELDS, PAIN_SYMPTOMS, VITAL_FIELDS, buildExamination, buildHistory, examValue, visitToForm,
} from "../../utils/visitForm";
import { listIntakeForms } from "../../utils/intakeSelfStore";
import "./Encounter.css";

const SYMPTOMS = [
  "Headache", "Fever", "Dizziness", "Nausea", "Vomiting", "Diarrhea",
  "Abdominal pain", "Cough", "Sore throat", "Skin rash", "Injury", "Dehydration", "Chest pain", "Shortness of breath",
  "Burning when urinating",
];
const ONSET_OPTIONS = ["Sudden", "Gradual", "Unknown"];
const EXAM_FINDINGS = [
  "Abdominal tenderness", "Skin redness", "Swelling", "Wheezing",
  "Reduced mobility", "Bone tenderness", "Deformity", "Unable to bear weight", "No abnormal findings",
];
const NO_FINDINGS = "No abnormal findings";
const TREATMENTS = [
  "Wound cleaning", "Wound dressing", "Bandaging", "Nebulization", "IV fluids", "Splint application", "Oxygen",
];
// "Further Treatment and Instructions" (before: "Non-medication treatment & patient instructions" – the same list)
const FURTHER_INSTRUCTIONS = [
  "Wound cleaning", "Wound dressing", "Bandaging", "Nebulization", "IV fluids",
  "Cold compress", "Splint application", "Rest", "Stay hydrated",
  "Avoid sun exposure", "Avoid swimming", "Avoid strenuous activity",
  "Dietary instructions", "Monitor symptoms", "Return if symptoms worsen",
];
const PERSONAL_MEASUREMENTS = ["systolic", "diastolic", "pulse", "temperature", "respiratoryRate", "oxygenSaturation", "weight",
  "consciousness", "oxygen", "spo2Scale", "pregnancyStatus", "gestationWeeks"];

const emptyForm = {
  symptoms: [],
  onset: "",
  duration: "",
  durationCustom: "",
  painSeverity: "",
  historyExtra: "",
  classification: "", // optional: a visit without one is saved as "Other", never as the first of the list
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
  diagnoses: [], // confirmed by the doctor
  suspected: [],
  investigations: [],
  disposition: "",
  dispositionOther: "",
  treatments: [],
  procedures: [], // "Further Treatment and Instructions"
  needsFollowUp: "no",
  followUpDate: "",
  followUpTime: "",
  followUpReason: "",
};

const initials = (name = "") =>
  name.split(" ").filter(Boolean).slice(0, 2).map((w) => w[0]).join("").toUpperCase();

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
/** The refusal form of a visit: what the doctor already wrote is printed, the rest stays an empty line. */
const refusalOf = (visit, patient, date) => ({
  kind: visit.disposition, patient, date, doctorName: getCurrentUser()?.name || "", complaint: visit.complaint,
  recommended: visit.disposition === "Refused investigation" ? (visit.investigations || []).map((i) => i.label)
    : visit.disposition === "Refused management" ? [...(visit.treatments || []), ...(visit.prescriptions || []).map((p) => p.name)] : [],
});
const hasVitals = (v) => v && VITAL_FIELDS.some((k) => v[k]);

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
  const [form, setForm] = useState(emptyForm);
  const [prescriptions, setPrescriptions] = useState([]);
  const [rx, setRx] = useState(() => ({ ...emptyRx, key: newKey() })); // the medicine being written, not prescribed yet
  const [decisions, setDecisions] = useState([]); // what the doctor did with the suggestions
  const [editing, setEditing] = useState(null); // the saved visit that is being corrected
  const [lastSaved, setLastSaved] = useState(null); // { id } of the visit saved last, for its prescription
  const [document_, setDocument] = useState(null); // id of the visit whose prescription is open
  const [refusal, setRefusal] = useState(null); // what the refusal form on the screen is filled with
  const [checking, setChecking] = useState(false);
  const [, setSavedCount] = useState(0); // re-read today's list after a save
  const [message, setMessage] = useState({ text: "", type: "" });
  const [saving, setSaving] = useState(false);
  const slowSaving = useSlow(saving);
  const submitting = useRef(false); // one save at a time: no double visit, prescription or stock deduction
  const formId = useRef(newFormId());
  const correcting = useRef(false); // a saved visit is open: a new nurse measurement is not mixed into it
  correcting.current = Boolean(editing);
  const openAfterSave = useRef(false); // "Save and open prescription"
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
    if (isDoctor() && isBackendEnabled() && !correcting.current) {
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

  const showPain = form.symptoms.some((s) => PAIN_SYMPTOMS.includes(s));
  const diagnosisOptions = (diagnosesByClassification[form.classification] || []).filter((d) => d !== OTHER);

  const choosePatient = (p) => {
    setPatientId(String(p.id));
    setQuery("");
    setOpen(false);
    setMessage({ text: "", type: "" });
  };

  const clearPatient = () => {
    if (editing) return; // a saved visit belongs to its patient
    // measurements belong to one person: they never stay in the form for the next patient
    setForm((f) => ({ ...f, ...Object.fromEntries(PERSONAL_MEASUREMENTS.map((key) => [key, ""])) }));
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

  const handleClassification = (e) => setForm({ ...form, classification: e.target.value });
  const setList = (field) => (list) => setForm((f) => ({ ...f, [field]: list }));

  // ---------- Correcting a saved visit ----------
  const startCorrection = (visit) => {
    setPatientId(String(visit.patientId));
    setEditing(visit);
    setFromFollowUpId("");
    setForm(visitToForm(visit, emptyForm, (key) => storedOptions(key.toUpperCase())));
    setPrescriptions((visit.prescriptions || []).map((p) => ({ ...emptyRx, ...p, dispensed: p.dispensed !== false, source: p.source || "CLINIC",
      key: newKey(), alreadyTaken: p.dispensed !== false ? Number(p.quantity) || 0 : 0 })));
    setRx({ ...emptyRx, key: newKey() });
    setDecisions([]);
    setLastSaved(null);
    setMessage({ text: "", type: "" });
    window.scrollTo?.(0, 0);
  };
  const isEmptyForm = () => JSON.stringify(form) === JSON.stringify(emptyForm) && prescriptions.length === 0 && !isStarted(rx);
  const correct = async (id) => {
    if (!isEmptyForm() && !window.confirm("The form has entries that are not saved. Open the saved visit and lose them?")) return;
    try {
      const visit = await loadEncounter(id);
      if (visit) startCorrection(visit);
    } catch (error) {
      setMessage({ text: error.message, type: "error" });
    }
  };
  // opened from the patient's visit history: /encounter?visit=12 (correct) or &document=1 (its prescription)
  const visitParam = searchParams.get("visit");
  const documentParam = searchParams.get("document");
  useEffect(() => {
    if (!visitParam || !isDoctor()) return;
    if (documentParam) setDocument(visitParam);
    else correct(visitParam);
    // eslint-disable-next-line react-hooks/exhaustive-deps -- once, when the page opens
  }, [visitParam, documentParam]);

  const allergyText = (name) => (selectedPatient && name ? allergyWarning(selectedPatient.allergies, name) : "");

  // ---------- Suggestions: accepted ones become entries of the doctor ----------
  const decideSuggestion = (s, decision) => {
    setDecisions((all) => [...all.filter((d) => d.id !== decision.id), decision]);
    if (decision.decision === "REJECTED") return;
    const label = decision.finalLabel;
    const same = (x) => x.toLowerCase() === label.toLowerCase(); // two problems can ask for the same test
    setForm((f) => (s.kind === "DIAGNOSIS"
      ? { ...f, suspected: f.suspected.some(same) ? f.suspected : [...f.suspected, label] }
      : { ...f, investigations: f.investigations.some((i) => same(i.label)) ? f.investigations
        : [...f.investigations, { label, category: s.category }] }));
  };
  // removed again by hand in the lists below = not accepted any more, neither on the screen nor in the saved decisions
  const liveDecisions = decisions.filter((d) => d.decision === "REJECTED"
    || (d.kind === "DIAGNOSIS" ? [...form.suspected, ...form.diagnoses] : form.investigations.map((i) => i.label))
      .some((x) => x.toLowerCase() === d.finalLabel.toLowerCase()));
  const undoSuggestion = (s, decision) => {
    setDecisions((all) => all.filter((d) => d.id !== decision.id));
    if (decision.decision === "REJECTED") return;
    setForm((f) => (s.kind === "DIAGNOSIS" ? { ...f, suspected: f.suspected.filter((d) => d !== decision.finalLabel) }
      : { ...f, investigations: f.investigations.filter((i) => !(i.label === decision.finalLabel && i.category === s.category)) }));
  };

  // Parts of the form the doctor closed (all open at the start)
  const [closed, setClosed] = useState(() => new Set());
  const toggleSection = (title) => setClosed((now) => {
    const next = new Set(now);
    if (next.has(title)) next.delete(title);
    else next.add(title);
    return next;
  });
  const SECTION_TITLES = ["Main Complaints", "History of present illness", "Vital signs (optional)", "Examination", "Suspected Diagnosis & Further Investigations", "Classification & diagnosis", "Treatment & instructions", "Prescription", "Follow-up"];

  // A message about a missing field: open every part so the field can be seen
  const fail = (text) => {
    setClosed(new Set());
    setMessage({ text, type: "error" });
  };

  // The visit as it is now in the form (decision support and saving use the same object)
  const buildVisit = () => ({
    patientId: selectedPatient.id,
    doctor: getCurrentUser()?.name,
    mainComplaints: form.symptoms,
    complaint: form.symptoms.join(", "),
    history: buildHistory(form),
    vitals: pickVitals(form),
    examination: buildExamination(form),
    classification: form.classification || "Other",
    diagnoses: form.diagnoses,
    suspectedDiagnoses: form.suspected,
    diagnosis: (form.diagnoses.length ? form.diagnoses : form.suspected).join("; "),
    diagnosisStatus: form.diagnoses.length ? "Confirmed" : "Provisional",
    investigations: form.investigations,
    investigation: form.investigations.map((i) => i.label).join(", "),
    disposition: form.disposition === OTHER ? form.dispositionOther.trim() : form.disposition,
    treatments: form.treatments,
    treatment: form.treatments.join("; "),
    furtherInstructions: form.procedures,
    instructions: form.procedures.join("; "),
    prescriptions: prescriptions.map(({ key, alreadyTaken, ...p }) => p),
    pregnancyStatus: female ? form.pregnancyStatus : "",
    gestationWeeks: form.gestationWeeks,
    status: "Completed",
    ...(editing ? { revision: editing.revision } : {}),
  });
  const currentVisit = selectedPatient ? buildVisit() : null;
  // the medicine being written is checked at once, before "Add medicine" (not yet prescribed)
  const rxMed = availableMeds.find((m) => String(m.id) === String(rx.medicationId));
  const replacesLine = prescriptions.some((p) => p.key === rx.key);
  const selectedMed = isStarted(rx) ? { ...rx, name: rx.medicationId ? rxMed?.name || rx.name : rx.name.trim(), selected: true } : null;
  const dssPrescriptions = selectedMed
    ? replacesLine ? prescriptions.map((p) => (p.key === rx.key ? selectedMed : p)) : [...prescriptions, selectedMed] : prescriptions;
  const dssStale = Boolean(dss && currentVisit && dss.key !== checkKey(currentVisit, dssPrescriptions)
    && dss.key !== checkKey(currentVisit, prescriptions)); // the check at saving leaves the selected medicine out
  const flags = dss && !dssStale ? fieldFlags(dss) : {};
  // a result for an older form says nothing about the medicines that are there now
  const medicinesKey = (list) => JSON.stringify(list.map((p) => [p.key, p.medicationId, p.name, p.activeIngredient, p.rxcui, p.route]));
  const checkOf = (key) => {
    const check = dss?.lineChecks?.[key];
    const line = dssPrescriptions.find((p) => p.key === key);
    return check && line && dss.checked?.[key] === medicinesKey([{ ...line, key }]) ? check : null;
  };
  const checkedBy = (list) => Object.fromEntries(list.map((p) => [p.key, medicinesKey([p])]));
  const onDssBusy = useCallback((busy, failed) => setChecking(busy && !failed), []);
  const storeCheck = useCallback((result) => setDss({ ...result, checked: checkedBy(result.lines) }),
    // eslint-disable-next-line react-hooks/exhaustive-deps -- pure helpers
    []);
  const flagClass = (field) => (flags[field] ? `enc-flag is-${flags[field]}` : undefined);
  const flagNote = (field) => flags[field] && <small className={`enc-flag-note is-${flags[field]}`}>{FLAG_NOTE[flags[field]]}</small>;

  const handleSubmit = async (e) => {
    e.preventDefault();
    openAfterSave.current = e.nativeEvent?.submitter?.dataset?.then === "document";
    if (!doctor) return fail("Only the doctor can save a visit.");
    if (!selectedPatient) return fail("Please select a patient first.");
    // A medicine chosen in the list but not added is NOT prescribed – never save it silently without it
    if (selectedMed) {
      return fail(`${selectedMed.name} is chosen but not added to the prescription. Press "${replacesLine ? "Save medicine" : "Add medicine"}" (or clear the choice) before saving.`);
    }
    if (form.symptoms.length === 0) return fail("Choose or add at least one main complaint.");
    if (!buildVisit().disposition) return fail(form.disposition === OTHER ? "Write the management." : "Choose the management.");
    const mistake = measurementsMessage(form);
    if (mistake) return fail(mistake);
    setMessage({ text: "", type: "" }); // an earlier "please choose …" is answered now

    const followUp = form.needsFollowUp === "yes";
    if (followUp) {
      if (!form.followUpDate || !form.followUpTime || !form.followUpReason.trim()) {
        return fail("Follow-up: enter the date, time and reason.");
      }
      const wrongDay = plannedDayMessage(form.followUpDate);
      if (wrongDay) return fail(`Follow-up: ${wrongDay}`);
      if (isSlotTaken(form.followUpDate, form.followUpTime)) {
        return fail(`The follow-up time ${form.followUpDate} ${form.followUpTime} is already booked. Choose another time.`);
      }
    }
    // Check the whole prescription first, so that nothing is taken from stock if one line fails
    for (const p of prescriptions.filter((x) => x.dispensed)) {
      const same = prescriptions.filter((x) => x.dispensed && String(x.medicationId) === String(p.medicationId));
      const total = same.reduce((sum, x) => sum + Number(x.quantity) - (x.alreadyTaken || 0), 0);
      if (total > getUsableStock(p.medicationId)) return fail(`Not enough ${p.name} in stock any more.`);
    }

    const visit = buildVisit();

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
      storeCheck(result);
      // corrected visit: what was acknowledged for it before is not asked again (the server compares the same way)
      const before = editing ? await apiFetch(`/api/dss/encounters/${editing.id}/acknowledgements`).catch(() => []) : [];
      const known = (a) => before.some((b) => b.ruleCode === a.ruleCode && (b.subject ?? "") === (a.subject ?? "") && a.messages.every((m) => before.some((x) => x.message === m)));
      result = { ...result, alerts: result.alerts.filter((a) => !known(a)) };
      if (unresolved(result).length > 0 || incompleteMedicines(result).length > 0) {
        submitting.current = false;
        setSaving(false);
        return setConfirmation({ result, visit, followUpData });
      }
      return saveToBackend(visit, followUpData, []);
    }
    const check = demoCheck(prescriptions, allergyText);
    if (check.alerts.length > 0) return setConfirmation({ result: check, visit, demo: true });
    return saveInDemo(visit);
  };

  // Demo mode (no backend): the same steps, one after the other, in this browser
  const saveInDemo = (visit) => {
    const user = getCurrentUser();
    const followUp = form.needsFollowUp === "yes";
    {
      const encounter = editing ? updateEncounter(editing.id, visit) : addEncounter(visit);

      // Prescribing reduces the stock (earliest-expiring batch first) – TA comment 7
      settleVisitStock(encounter.id, prescriptions, { user: user?.name });
      setLastSaved(encounter);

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
    let savedId = null;
    try {
      const links = { followUp: followUpData, fromFollowUpId: fromFollowUp?.id, acknowledgedAlerts, submissionId: formId.current,
        nurseVitalSignsId: nurseVitals?.id ?? null, suggestionDecisions: liveDecisions.map(({ id, ...d }) => d) };
      const saved = editing ? await correctEncounter(editing.id, visit, links) : await submitEncounter(visit, links);
      savedId = saved.id;
      setLastSaved(saved);
      formId.current = newFormId();
      await Promise.all([syncMedications(), syncFollowUps("staff")]);
    } catch (error) {
      submitting.current = false;
      setSaving(false);
      return fail(error.message);
    }
    submitting.current = false;
    setSaving(false);
    if (openAfterSave.current) setDocument(savedId);
    return finishSave(Boolean(followUpData));
  };

  // values typed under "Other" in a dropdown are kept for later (refused ones simply stay in this visit)
  const keepTyped = () => {
    EXAM_SYSTEMS.forEach(({ key }) => form[key] === OTHER && examValue(form, key) && keepOption(key.toUpperCase(), examValue(form, key)).catch(() => {}));
    if (form.disposition === OTHER && form.dispositionOther.trim()) keepOption("DISPOSITION", form.dispositionOther).catch(() => {});
  };

  const cancelCorrection = () => {
    setEditing(null);
    setForm(emptyForm);
    setPrescriptions([]);
    setRx({ ...emptyRx, key: newKey() });
    setDss(null);
    setMessage({ text: "", type: "" });
  };

  const finishSave = (followUp) => {
    keepTyped();
    const corrected = Boolean(editing);
    setEditing(null);
    setDecisions([]);
    setForm(emptyForm);
    setPrescriptions([]);
    setRx({ ...emptyRx, key: newKey() });
    setFromFollowUpId("");
    setDss(null);
    setNurseVitals(null);
    setSavedCount((n) => n + 1);
    return setMessage({
      text: `Visit ${corrected ? "corrected" : "saved"}${prescriptions.some((p) => p.dispensed) ? " – stock updated" : ""}${followUp ? " – follow-up planned" : ""}${fromFollowUp ? " – follow-up completed" : ""}.`,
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
    const { visit, followUpData, demo } = confirmation;
    setConfirmation(null);
    if (demo) return saveInDemo({ ...visit, acknowledgedAlerts });
    return saveToBackend(visit, followUpData, acknowledgedAlerts);
  };

  return (
    <div className="enc-page">
      {refusal && <RefusalForm {...refusal} onClose={() => setRefusal(null)} />}
      {document_ && <PrescriptionDialog encounterId={document_} onClose={() => setDocument(null)} />}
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
            <h3><EncounterIcon size={18} /> {editing ? `Correct the visit of ${editing.date} ${editing.time}` : "New visit"}</h3>
            {editing && <button type="button" className="btn btn-outline btn-sm" onClick={cancelCorrection}>Cancel correction</button>}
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
                  {!editing && <button type="button" className="btn btn-outline" onClick={clearPatient}>Change</button>}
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
            <span className="enc-hint enc-required-note">Required: main complaint and management. Everything else is optional.</span>
            <button type="button" className="enc-link" onClick={() => setClosed(new Set())}>Open all</button>
            <button type="button" className="enc-link" onClick={() => setClosed(new Set(SECTION_TITLES))}>Close all</button>
          </div>

          {/* ---------- 1. Main complaints ---------- */}
          <Section title="Main Complaints" open={!closed.has("Main Complaints")} onToggle={() => toggleSection("Main Complaints")}>
            <ChipPicker titled label="Main Complaints" options={SYMPTOMS} value={form.symptoms} onChange={setList("symptoms")}
                        category="MAIN_COMPLAINT" otherLabel="Other complaint" searchable />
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
                      {[...examinationOptions[key].filter((o) => o !== OTHER), ...storedOptions(key.toUpperCase()), OTHER].map((o) => (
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

            <ChipPicker label="Findings" options={EXAM_FINDINGS} value={form.findings} category="FINDING" otherLabel="Other finding"
                        onChange={(list) => {
                          const added = list.find((x) => !form.findings.includes(x));
                          setList("findings")(added === NO_FINDINGS ? [NO_FINDINGS] : added ? list.filter((x) => x !== NO_FINDINGS) : list);
                        }} />

            <label>
              Local / additional findings (optional)
              <input name="local" placeholder="Local examination findings"
                     value={form.local} onChange={handleChange} />
            </label>
          </Section>

          {/* ---------- 4. Suspected diagnosis & further investigations ---------- */}
          <Section title="Suspected Diagnosis & Further Investigations" open={!closed.has("Suspected Diagnosis & Further Investigations")}
                   onToggle={() => toggleSection("Suspected Diagnosis & Further Investigations")}>
            <SuggestionPanel patientId={selectedPatient?.id} decisions={liveDecisions} onDecide={decideSuggestion} onUndo={undoSuggestion}
                             requested={[...form.investigations.map((i) => ({ kind: "INVESTIGATION", label: i.label })),
                               ...[...form.suspected, ...form.diagnoses].map((label) => ({ kind: "DIAGNOSIS", label }))]}
                             vitalSigns={currentVisit ? encounterToApi(currentVisit).vitalSigns : null}
                             findings={[...form.symptoms, buildHistory(form), ...form.findings, form.local, ...EXAM_SYSTEMS.map(({ key }) => examValue(form, key))]} />
            <ChipPicker label="Suspected diagnoses" options={[]} value={form.suspected} onChange={setList("suspected")} category="DIAGNOSIS"
                        otherLabel="Suspected diagnosis" searchable hint="Not confirmed. The patient never sees them on the prescription." />
            <InvestigationPicker value={form.investigations} onChange={setList("investigations")} />
          </Section>

          {/* ---------- 5. Classification & diagnosis ---------- */}
          <Section title="Classification & diagnosis" open={!closed.has("Classification & diagnosis")} onToggle={() => toggleSection("Classification & diagnosis")}>

            <label>
              Classification
              <select name="classification" value={form.classification} onChange={handleClassification}>
                <option value="">Not chosen</option>
                {caseClassifications.map((c) => (
                  <option key={c} value={c}>{c}</option>
                ))}
              </select>
            </label>

            <ChipPicker label="Diagnosis (confirmed by the doctor)" options={diagnosisOptions} value={form.diagnoses} onChange={setList("diagnoses")}
                        category="DIAGNOSIS" otherLabel="Other diagnosis" searchable
                        hint={form.classification ? undefined : "Choose a classification to see its usual diagnoses, or add one below."} />
            {form.suspected.length > 0 && (
              <div className="enc-confirm-suspected">
                <span className="enc-hint">Still suspected:</span>
                {form.suspected.map((d) => (
                  <button key={d} type="button" className="enc-link" onClick={() => setForm((f) => ({ ...f, suspected: f.suspected.filter((x) => x !== d),
                    diagnoses: f.diagnoses.includes(d) ? f.diagnoses : [...f.diagnoses, d] }))}>
                    Confirm "{d}"
                  </button>
                ))}
              </div>
            )}
          </Section>

          {/* ---------- 5. Treatment ---------- */}
          <Section title="Treatment & instructions" open={!closed.has("Treatment & instructions")} onToggle={() => toggleSection("Treatment & instructions")}>

            <div className="enc-grid enc-grid-2">
              <label>
                <span>Management <span className="required" aria-hidden="true">*</span></span>
                <select name="disposition" value={form.disposition} onChange={handleChange}>
                  <option value="">Select…</option>
                  {[...dispositionOptions.filter((o) => o !== OTHER), ...storedOptions("DISPOSITION"),
                    ...(form.disposition && !dispositionOptions.includes(form.disposition) && !storedOptions("DISPOSITION").includes(form.disposition) ? [form.disposition] : []),
                    OTHER].map((o) => (
                    <option key={o} value={o}>{o}</option>
                  ))}
                </select>
                {form.disposition === OTHER && (
                  <input name="dispositionOther" placeholder="Write it here" aria-label="Management - other"
                         value={form.dispositionOther} onChange={handleChange} />
                )}
              </label>
              {REFUSALS[form.disposition] && (
                <div className="enc-refusal">
                  <span className="enc-hint">The patient signs a refusal form.</span>
                  <button type="button" className="btn btn-outline" disabled={!selectedPatient}
                          onClick={() => setRefusal(refusalOf(buildVisit(), selectedPatient, editing?.date || today))}>
                    <PrinterIcon size={16} /> Print refusal form
                  </button>
                </div>
              )}
            </div>

            <ChipPicker label="Treatment" options={TREATMENTS} value={form.treatments} onChange={setList("treatments")} category="TREATMENT" otherLabel="Other treatment" />
            <ChipPicker label="Further Treatment and Instructions" options={FURTHER_INSTRUCTIONS} value={form.procedures} onChange={setList("procedures")}
                        category="INSTRUCTION" otherLabel="Other instruction" />
          </Section>

          {/* ---------- 7. Prescription ---------- */}
          <Section title="Prescription" open={!closed.has("Prescription")} onToggle={() => toggleSection("Prescription")}>
            <PrescriptionEditor lines={prescriptions} onLines={setPrescriptions} draft={rx} onDraft={setRx} stock={availableMeds}
                                allergyText={allergyText} checkOf={checkOf} checking={isBackendEnabled() && Boolean(selectedPatient) && checking} />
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

          <DssPanel visit={currentVisit} prescriptions={dssPrescriptions} result={dss} onResult={storeCheck} onBusy={onDssBusy} stale={dssStale}
                    context={selectedPatient ? [selectedPatient.allergies, selectedPatient.chronicDiseases, selectedPatient.currentMedicines].join("|") : ""} />
          {confirmation && (
            <DssConfirmDialog result={confirmation.result} onReview={reviewWarnings} onConfirm={acknowledgeAndSave} />
          )}
          <div className="enc-save-bar">
            <button type="submit" className="btn btn-primary" disabled={saving}>{saving ? "Saving…" : editing ? "Save correction" : "Save visit"}</button>
            <button type="submit" className="btn btn-outline" disabled={saving || !isBackendEnabled()} data-then="document"
                    title="Saves the visit, then opens the prescription to generate, send, print or download it">
              Save and open prescription
            </button>
          </div>
          {slowSaving && <small className="enc-hint" role="status">Still saving – the server is slow or just starting. Please keep this page open; nothing you typed is lost.</small>}
          {!isBackendEnabled() && <small className="enc-hint">Prescription documents and the patient's portal copy need the clinic's server.</small>}
          {message.text && (
            <p className={`enc-message ${message.type}`}>
              {message.text}
              {message.type === "success" && lastSaved && isBackendEnabled() && (
                <button type="button" className="enc-link" onClick={() => setDocument(lastSaved.id)}>Generate, send or print the prescription</button>
              )}
            </p>
          )}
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
                          {(v.diagnoses?.length > 0 || (!v.diagnoses && v.diagnosisStatus === "Confirmed")) && (
                            <p><b>Diagnosis:</b> {v.diagnoses?.join("; ") || v.diagnosis}</p>
                          )}
                          {(v.suspectedDiagnoses?.length > 0 || (!v.suspectedDiagnoses && v.diagnosis && v.diagnosisStatus !== "Confirmed")) && (
                            <p><b>Suspected:</b> {v.suspectedDiagnoses?.join("; ") || v.diagnosis}</p>
                          )}
                          {v.investigation && <p><b>Investigations:</b> {v.investigation}</p>}
                          {v.disposition && <p><b>Management:</b> {v.disposition}</p>}
                          {v.prescriptions?.length > 0 && (
                            <p>
                              <b>Prescription:</b>{" "}
                              {v.prescriptions.map((p) => `${p.name}${p.quantity ? ` × ${p.quantity}` : ""}${p.dose ? ` (${p.dose}${p.frequency ? `, ${p.frequency}` : ""})` : ""}`).join("; ")}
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
                    <div className="enc-row-side">
                      <span className="badge badge-muted">{v.classification}</span>
                      {doctor && <button type="button" className="enc-link" onClick={() => correct(v.id)}>Correct</button>}
                      {doctor && p && REFUSALS[v.disposition] && <button type="button" className="enc-link" onClick={() => setRefusal(refusalOf(v, p, v.date))}>Refusal form</button>}
                      {doctor && isBackendEnabled() && <button type="button" className="enc-link" onClick={() => setDocument(v.id)}>Prescription</button>}
                    </div>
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