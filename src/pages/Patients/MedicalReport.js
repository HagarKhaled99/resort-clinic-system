import { useEffect, useState } from 'react';
import PrintDialog from '../../components/PrintDialog/PrintDialog';
import { fetchFile, isBackendEnabled } from '../../utils/api';

/**
 * The patient's medical report: arrival to departure with every visit in between. The server makes it from the saved visits
 * each time it is opened, so it is always up to date.
 */
export default function MedicalReport({ patient, onClose }) {
  const [html, setHtml] = useState(null);
  const [error, setError] = useState(isBackendEnabled() ? '' : "The medical report needs the clinic's server.");
  const [busy, setBusy] = useState(false);
  const path = `/api/patients/${patient.id}/medical-report`;
  useEffect(() => {
    if (isBackendEnabled()) fetchFile(`${path}/html`, 'text').then(setHtml).catch((e) => setError(e.message));
  }, [path]);

  const download = async () => {
    setBusy(true);
    setError('');
    try {
      const url = URL.createObjectURL(await fetchFile(`${path}/pdf`, 'blob'));
      const link = document.createElement('a');
      link.href = url;
      link.download = `medical-report-${patient.id}.pdf`;
      link.click();
      setTimeout(() => URL.revokeObjectURL(url), 10000);
    } catch (e) {
      setError(e.message);
    }
    setBusy(false);
  };

  return (
    <PrintDialog title={`Medical report – ${patient.name}`} html={html} error={error} printLabel="Print report" onClose={onClose}>
      <button type="button" className="btn btn-outline" disabled={!html || busy} onClick={download}>{busy ? 'Preparing…' : 'Download PDF'}</button>
    </PrintDialog>
  );
}
