// Laboratory tests and imaging the doctor can request. A starting list – the doctor adds others under "Other".
export const INVESTIGATION_GROUPS = [
  { title: 'Laboratory', items: [
    { category: 'LAB_BLOOD', label: 'Blood', options: ['Complete blood count (CBC)', 'C-reactive protein (CRP)', 'Blood glucose',
      'Electrolytes', 'Kidney function (urea, creatinine)', 'Liver function tests', 'Troponin', 'Blood culture',
      'D-dimer', 'Amylase or lipase', 'Malaria rapid test / blood smear', 'Dengue test (PCR / antibodies)', 'Venous blood gas (hospital)'] },
    { category: 'LAB_URINE', label: 'Urine', options: ['Urinalysis', 'Urine culture', 'Pregnancy test (urine)'] },
    { category: 'LAB_OTHER', label: 'Other laboratory', options: ['Stool culture', 'Rapid strep A test', 'Throat culture (if the rapid test is negative)',
      'Wound swab', 'Ketones (urine or blood)', 'STI test (NAAT: chlamydia, gonorrhoea, trichomonas)'] },
  ] },
  { title: 'Imaging and other tests', items: [
    { category: 'XRAY', label: 'X-ray', options: ['Chest X-ray', 'X-ray ankle', 'X-ray foot', 'X-ray knee', 'X-ray wrist', 'X-ray hand', 'X-ray shoulder',
      'X-ray of the injured part'] },
    { category: 'ULTRASOUND', label: 'Ultrasound', options: ['Ultrasound abdomen', 'Ultrasound pelvis', 'Ultrasound soft tissue', 'Ultrasound kidneys', 'Doppler ultrasound leg'] },
    { category: 'CT', label: 'CT', options: ['CT head', 'CT abdomen and pelvis', 'CT chest', 'CT angiogram of the chest'] },
    { category: 'MRI', label: 'MRI', options: ['MRI knee', 'MRI spine', 'MRI brain'] },
    { category: 'OTHER', label: 'Other', options: ['ECG', 'Otoscopy', 'Peak flow measurement', 'Specialist eye examination (slit lamp)', 'Lumbar puncture (hospital)'] },
  ] },
];
/** Not possible in the resort clinic: CT and MRI, and everything named "(hospital)". */
export const needsHospital = ({ category, label }) => ['CT', 'MRI'].includes(category) || /\(hospital\)/i.test(label);
export const INVESTIGATION_LABEL = Object.fromEntries(INVESTIGATION_GROUPS.flatMap((g) => g.items.map((i) => [i.category, i.label])));
