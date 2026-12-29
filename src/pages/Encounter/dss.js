import { apiFetch } from "../../utils/api";
import { encounterToApi } from "../../utils/encounterStore";

/**
 * Decision support for the visit form – shared by the automatic (reactive) panel, its Recheck button and the check when the
 * doctor saves. The rules run in the backend (/api/dss/clinical and /api/dss/medication); this file only sends the form
 * as it is now and arranges the answer for the screen.
 */

const RANK = ["INFO", "WARNING", "HIGH", "CRITICAL"];
const rank = (severity) => RANK.indexOf(severity);

/** The severities of the rules in everyday words – the same words in the panel, beside a medicine and before saving. */
export const SEVERITY_WORDS = { CRITICAL: "Serious – stop and check", HIGH: "Take care", WARNING: "Please check", INFO: "Good to know" };

// alert subject -> form field (to highlight it) and a readable name
const SUBJECTS = {
  rr: ["respiratoryRate", "Respiration rate"], spo2: ["oxygenSaturation", "SpO₂"], sbp: ["systolic", "Systolic BP"],
  pulse: ["pulse", "Pulse"], temp: ["temperature", "Temperature"], temperature: ["temperature", "Temperature"],
  consciousness: ["consciousness", "Consciousness"], air: ["oxygen", "Air or oxygen"], "SpO2 scale": ["spo2Scale", "SpO₂ scale"],
  pregnancy: ["pregnancyStatus", "Pregnancy"],
};
export const subjectLabel = (subject) => SUBJECTS[subject]?.[1] || subject || "";

/** The request body of the clinical check: the visit form as it is now (nothing is filled in with "normal"). */
const clinicalBody = (visit) => {
  const b = encounterToApi(visit);
  return { patientId: b.patientId, vitalSigns: b.vitalSigns, complaint: b.complaint || null,
    pregnancyStatus: b.pregnancyStatus, gestationWeeks: b.gestationWeeks };
};

/** Said word for word whenever a medicine could not be checked completely. */
export const SAFETY_INCOMPLETE = "Medication safety check incomplete – doctor review required.";
/** The always-on allergy warning has no rule number of the medication rules, but it is about a medicine. */
const aboutMedicine = (a) => a.ruleCode.startsWith("MED") || a.ruleCode === "ALLERGY";

/** The medicines as the backend checks them: of the stock (id), of the catalogue (rxcui) or typed by hand (name). */
const medicineBody = (p) => (p.medicationId
  ? { key: p.key ?? null, medicationId: Number(p.medicationId), route: p.route || null }
  : { key: p.key ?? null, name: String(p.name || "").trim(), activeIngredient: String(p.activeIngredient || "").trim() || null,
    rxcui: p.rxcui || null, route: p.route || null });

/** Identifies the form contents a result belongs to – a different key means the form changed since the check. */
export const checkKey = (visit, prescriptions) =>
  JSON.stringify({ ...clinicalBody(visit), meds: prescriptions.map(medicineBody) });

/**
 * Runs both checks on the current form and prescription lines. A line with `selected: true` is the medicine chosen in the
 * prescription box but not added yet – it is checked straight away, so a conflict shows before it is prescribed.
 */
export async function runDssCheck(visit, prescriptions) {
  const body = clinicalBody(visit);
  const [clinical, medication] = await Promise.all([
    apiFetch("/api/dss/clinical", { method: "POST", body }),
    prescriptions.length
      ? apiFetch("/api/dss/medication", { method: "POST", body: { patientId: body.patientId, medicines: prescriptions.map(medicineBody),
          pregnancyStatus: body.pregnancyStatus, gestationWeeks: body.gestationWeeks } })
      : null,
  ]);
  const result = summarize({ clinical, medication }, checkKey(visit, prescriptions));
  return { ...result, lines: prescriptions, selected: prescriptions.filter((p) => p.selected).map((p) => p.name) };
}

/**
 * One card per rule and subject: the same rule for the same thing (e.g. two allergy entries naming the same ingredient)
 * is shown once, with every message kept in its details.
 */
export function summarize({ clinical, medication }, key) {
  const lines = medication?.lines || [];
  const cards = [];
  const byKey = new Map();
  [...clinical.alerts, ...lines.flatMap((l) => l.alerts)].forEach((a) => {
    const id = `${a.ruleCode}|${a.subject ?? ""}`;
    const card = byKey.get(id);
    if (!card) {
      const fresh = { ...a, key: id, messages: [a.message] };
      byKey.set(id, fresh);
      cards.push(fresh);
      return;
    }
    if (!card.messages.includes(a.message)) card.messages.push(a.message);
    if (rank(a.severity) > rank(card.severity)) card.severity = a.severity;
  });
  cards.sort((x, y) => rank(y.severity) - rank(x.severity));
  return {
    key, demoMode: Boolean(clinical.demoMode), news2: clinical.news2, alerts: cards, history: clinical.history || null,
    pregnancy: clinical.pregnancyStatusUsed || null,
    incomplete: lines.flatMap((l) => (l.incomplete || []).map((i) => `${l.medicationName}: ${i}`)),
    medicineChecks: lines.filter((l) => l.incomplete?.length).map((l) => ({ name: l.medicationName, reasons: l.incomplete })),
    // the answer for one line of the form (by its key)
    lineChecks: Object.fromEntries(lines.filter((l) => l.key).map((l) => [l.key, { alerts: l.alerts, incomplete: l.incomplete || [],
      notice: l.safetyNotice || (l.incomplete?.length ? SAFETY_INCOMPLETE : ""), ingredients: l.ingredients || [], identification: l.identification || null }])),
    withheld: [...new Set([...(clinical.withheldRules || []), ...(medication?.withheldRules || [])])],
  };
}

/** Demo mode (no server, so no rules): only the documented allergies are compared; everything else is said to be unchecked. */
export function demoCheck(prescriptions, allergyText) {
  const alerts = prescriptions.map((p) => [p, allergyText(p.name)]).filter(([, text]) => text)
    .map(([p, text]) => ({ key: `ALLERGY|${p.name}`, ruleCode: "ALLERGY", subject: p.name, severity: "CRITICAL", title: "Allergy conflict", message: text, messages: [text] }));
  return { alerts, medicineChecks: [], history: null };
}

/*
 * Presentation only – the rules, their severities and what must be acknowledged are unchanged (backend).
 * Rules that report MISSING information (a measurement, the pregnancy or allergy status, label data) are shown apart from
 * real clinical warnings, in one compact assessment card. CDS-01 is the NEWS2 score itself and is shown in that card.
 */
const MISSING_RULES = ["CDS-08", "CDS-11", "CDS-13", "MED-11", "MED-12", "MED-13", "MED-14"];
export const isMissingInfo = (a) => MISSING_RULES.includes(a.ruleCode);
const isNews2Score = (a) => a.ruleCode === "CDS-01";
/** Real clinical and medication-safety findings (no missing-data notes, not the NEWS2 score itself). */
export const clinicalAlerts = (result) => (result?.alerts || []).filter((a) => !isMissingInfo(a) && !isNews2Score(a));
export const missingAlerts = (result) => (result?.alerts || []).filter(isMissingInfo);
export const news2Alert = (result) => (result?.alerts || []).find(isNews2Score) || null;

const MISSING_LABEL = {
  "CDS-11": () => "Pregnancy status not recorded",
  "CDS-13": () => "Allergy status unknown",
  "MED-11": (s) => `${s}: interaction check not complete`,
  "MED-12": (s) => `${s}: no product label to check against`,
  "MED-13": (s) => `${s}: medicine check incomplete – allergy status unknown`,
  "MED-14": (s) => `${s}: medicine check incomplete – pregnancy status or gestation unknown`,
};
/** One short line per missing item (CDS-08 is covered by the NEWS2 line of the assessment card). */
export const missingLabel = (a) => (MISSING_LABEL[a.ruleCode] ? MISSING_LABEL[a.ruleCode](a.subject) : a.title);

/**
 * Medicine checks that could not be completed (no product label, unknown allergy or pregnancy status …), one entry per
 * medicine. With a documented allergy this is the case the doctor must not miss: the allergy could not be fully checked
 * against this medicine, so it is said explicitly – never summarised as "no warnings".
 */
export function incompleteMedicines(result) {
  const allergies = result?.history?.allergyStatus === "DOCUMENTED" ? result.history.allergies : "";
  return (result?.medicineChecks || []).map((m) => {
    const noLabel = m.reasons.some((r) => r.startsWith("no label"));
    return {
      name: m.name, selected: (result.selected || []).includes(m.name), reasons: m.reasons,
      allergyNote: noLabel && allergies
        ? `No product label: allergy classes and contraindications could not be checked. Documented allergy: ${allergies} – check it yourself before prescribing.`
        : "",
    };
  });
}

/** Everything that keeps the assessment incomplete, said once (medicine checks are listed apart, per medicine). */
export function incompleteItems(result) {
  if (!result) return [];
  const items = [];
  const news2 = result.news2;
  if (news2?.status === "INCOMPLETE" && news2.missing?.length) items.push(`NEWS2 measurements: ${news2.missing.join(", ")}`);
  missingAlerts(result).filter((a) => !a.ruleCode.startsWith("MED") && a.ruleCode !== "CDS-08")
    .forEach((a) => items.push(missingLabel(a)));
  return [...new Set(items)];
}

const PREGNANCY = { PREGNANT: "pregnant", RECENTLY_PREGNANT: "recently pregnant", NOT_PREGNANT: "not pregnant",
  UNKNOWN: "not recorded", NOT_APPLICABLE: "not applicable" };

/** The patient data that triggered a warning, as far as the result tells it (never invented). */
export function triggerText(a, result) {
  if (aboutMedicine(a)) {
    const parts = [`${(result?.selected || []).includes(a.subject) ? "Selected (not added yet)" : "Prescribed"}: ${a.subject}`];
    if (["MED-01", "MED-02", "ALLERGY"].includes(a.ruleCode) && result?.history?.allergies) parts.push(`Recorded allergy: ${result.history.allergies}`);
    if (["MED-04", "MED-05", "MED-06"].includes(a.ruleCode) && result?.pregnancy) parts.push(`Pregnancy: ${PREGNANCY[result.pregnancy] || result.pregnancy}`);
    return parts.join(" · ");
  }
  // the measured value as the NEWS2 part reports it (with its unit); "temperature" and "temp" are the same field
  const field = SUBJECTS[a.subject]?.[0];
  const part = (result?.news2?.parts || []).find((p) => p.parameter === a.subject || (field && SUBJECTS[p.parameter]?.[0] === field));
  if (part?.value != null) return `${part.label}: ${part.value}`;
  if (a.subject === "NEWS2 aggregate" && a.score != null) {
    return `NEWS2 total ${a.score}${result?.news2?.status === "INCOMPLETE" ? " (partial – some measurements missing)" : ""}`;
  }
  return a.subject ? subjectLabel(a.subject) : "";
}

/** The NEWS2 text for the collapsed header: an incomplete score is never shown as a plain number. */
export function news2Label(news2) {
  if (!news2) return "";
  if (news2.status === "CALCULATED") return `NEWS2 ${news2.total}`;
  if (news2.status === "INCOMPLETE") return news2.total > 0 ? `NEWS2 ≥ ${news2.total} (partial)` : "NEWS2 incomplete";
  return "";
}

/** Warnings the doctor must acknowledge before saving (the backend checks the same). Repeats shown earlier are not. */
export const unresolved = (result) =>
  (result?.alerts || []).filter((a) => rank(a.severity) >= 1 && !String(a.repeatNote || "").startsWith("Already"));

/** form field -> "critical" | "warning" | "missing", to highlight the fields the result is about. */
export function fieldFlags(result) {
  const flags = {};
  const set = (field, flag) => {
    const order = ["missing", "warning", "critical"];
    if (field && order.indexOf(flag) > order.indexOf(flags[field])) flags[field] = flag;
  };
  (result?.news2?.parts || []).forEach((p) => {
    if (p.status === "MISSING" || p.status === "IMPOSSIBLE") set(SUBJECTS[p.parameter]?.[0], "missing");
  });
  (result?.alerts || []).forEach((a) => {
    if (rank(a.severity) < 1) return;
    set(SUBJECTS[a.subject]?.[0], isMissingInfo(a) ? "missing" : a.severity === "CRITICAL" ? "critical" : "warning");
  });
  return flags;
}

/** Medicine name -> highest severity among its alerts (to mark the prescription line). */
export function medicineFlags(result) {
  const flags = {};
  (result?.alerts || []).forEach((a) => {
    if (aboutMedicine(a) && a.subject && rank(a.severity) >= 1 && !isMissingInfo(a)) {
      if (!flags[a.subject] || rank(a.severity) > rank(flags[a.subject])) flags[a.subject] = a.severity;
    }
  });
  return flags;
}

const OTHER_MEDICINE = "Choose another medicine, or check first that this one is safe for this patient.";
const WITH_REASON = "Choose another medicine. If you keep this one, write your reason when you save.";
// NEWS2: the bands and answers of the RCP are for hospitals; for the community the RCP set no thresholds for action. Both are said.
const CLINIC_STEPS = "Then follow the clinic's own emergency steps.";
const allergyHeading = (s, a) => (a.match === "POSSIBLE" || a.severity === "INFO" ? `${s} may match an allergy in the record` : `The patient is allergic to ${s}`);
const allergyGroupHeading = (s, a) => (a.match === "POSSIBLE" ? allergyHeading(s, a) : `${s} fits an allergy in the patient's record`);
const pregnancyHeading = (s) => `${s} can harm the baby in this pregnancy`;
// rule -> [what is wrong, what to do]. Only wording: the rule, its severity and its full text are unchanged (details).
const PLAIN = {
  ALLERGY: [allergyGroupHeading, WITH_REASON],
  "MED-01": [allergyHeading, WITH_REASON],
  "MED-02": [allergyGroupHeading, WITH_REASON],
  "MED-03": [(s) => `${s} may not be suitable for this patient`, OTHER_MEDICINE],
  "MED-04": [pregnancyHeading, "Check the week of pregnancy, or choose another medicine."],
  "MED-05": [pregnancyHeading, "Check the week of pregnancy, or choose another medicine."],
  "MED-07": [(s) => `${s}: the same active ingredient twice`, "Check if the patient needs both, and the total dose."],
  "MED-08": [(s) => `${s}: two medicines of the same pain-relief group (NSAID)`, "Check if the patient really needs both."],
  "MED-09": [(s) => `${s} may not go well with another medicine`, "Check the two medicines together before you prescribe."],
  "MED-10": [(s) => `${s} should not be taken with another medicine`, WITH_REASON],
  "MED-15": [(s) => `${s} may not go well with another medicine`, "Check the two medicines together before you prescribe."],
  "MED-16": [(s) => `${s} may not be suitable for this patient`, OTHER_MEDICINE],
  "CDS-02": [(s) => `${subjectLabel(s)} is far from normal`, `Look at the patient now and measure again. One value like this needs an urgent review by the doctor (RCP, hospital). ${CLINIC_STEPS}`],
  "CDS-03": [() => "The vital signs together show a medium risk", `Look at the patient now: urgent assessment by the doctor, and measure at least every hour (RCP, hospital: 5–6). ${CLINIC_STEPS}`],
  "CDS-04": [() => "The vital signs together show a high risk", `Emergency: the doctor sees the patient now. Watch the vital signs all the time and consider the ambulance and transfer to a hospital (RCP, hospital: 7 or more). ${CLINIC_STEPS}`],
  "CDS-09": [(s) => `${subjectLabel(s)} could not be measured`, `Respond immediately: look at the patient first, then try again (RCP, hospital). ${CLINIC_STEPS}`],
  "CDS-10": [(s) => `${subjectLabel(s)}: this value is not possible`, "Measure again and correct the number."],
};
/** { heading, action } of a warning in everyday words; a rule without its own words keeps its title. */
export function plainWords(a) {
  const words = a.subject && PLAIN[a.ruleCode];
  // only a serious warning asks for a reason when the visit is saved
  const action = words?.[1] === WITH_REASON && a.severity !== "CRITICAL" ? OTHER_MEDICINE : words?.[1];
  return words ? { heading: words[0](a.subject, a), action } : { heading: a.title, action: "" };
}

/** First sentence of a message – the short line on a card; the full text is in the details. */
export const shortText = (text = "") => {
  // "the U.S. label of X (oral), 2026-12-01, says: …" – "U.S." is no end of a sentence, and the reason has to fit on the card
  const plain = String(text).replace(/the U\.S\. label of .*?, says: /, 'U.S. label: ').replace(/U\.S\./g, 'US');
  const m = plain.match(/^.+?[.!?](\s|$)/);
  const first = (m ? m[0] : plain).trim();
  return first.length > 160 ? `${first.slice(0, 157)}…` : first;
};
