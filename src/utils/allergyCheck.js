// Warns the doctor when a prescribed medicine matches a patient allergy (owner: Menna).
// Same rules as AllergyChecker.java in the backend.

const GROUPS = {
  penicillin: ['penicillin', 'amoxicillin', 'ampicillin', 'augmentin', 'flucloxacillin'],
  aspirin: ['aspirin', 'acetylsalicylic'],
  painkiller: ['aspirin', 'ibuprofen', 'diclofenac', 'naproxen'],
  ibuprofen: ['ibuprofen'],
  nsaid: ['aspirin', 'ibuprofen', 'diclofenac', 'naproxen'],
  sulfa: ['sulfamethoxazole', 'co-trimoxazole'],
};

/** Returns a warning text, or '' when there is no known conflict. */
export function allergyWarning(allergies, medicationName) {
  const allergyText = String(allergies || '').toLowerCase().trim();
  const med = String(medicationName || '').toLowerCase();
  if (!allergyText || allergyText === 'none' || !med) return '';

  const firstWord = med.split(/[\s\d]/)[0];
  if (firstWord && allergyText.includes(firstWord)) {
    return `Patient is allergic to ${allergies} – check ${medicationName}.`;
  }
  const group = Object.entries(GROUPS).find(
    ([key, meds]) => allergyText.includes(key) && meds.some((m) => med.includes(m))
  );
  return group ? `Patient is allergic to ${group[0]} – ${medicationName} belongs to that group.` : '';
}

export const hasAllergy = (allergies) => Boolean(allergies) && String(allergies).trim().toLowerCase() !== 'none';

/**
 * The allergies text without repeated entries ("Penicillin (rash), penicillin" -> "Penicillin (rash)"). Entries naming the
 * same allergen are shown once, keeping the one with the most clinical detail (reaction, severity).
 */
export function uniqueAllergies(allergies) {
  const base = (s) => s.toLowerCase().replace(/\(.*?\)/g, ' ').replace(/\ballergy\b/g, ' ').replace(/\s+/g, ' ').trim();
  const kept = [];
  String(allergies || '').split(/[,;\n]/).map((s) => s.trim()).filter(Boolean).forEach((entry) => {
    const i = kept.findIndex((k) => base(k) === base(entry));
    if (i === -1) kept.push(entry);
    else if (entry.length > kept[i].length) kept[i] = entry;
  });
  return kept.join(', ');
}
