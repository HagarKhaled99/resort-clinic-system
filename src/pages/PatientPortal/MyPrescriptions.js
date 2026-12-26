import { useCallback, useEffect, useRef, useState } from 'react';
import { apiFetch, fetchFile, isBackendEnabled } from '../../utils/api';

export const PRESCRIPTION_TEXT = {
  en: { title: 'My Prescriptions', hint: 'Prescriptions the doctor sent you – view, download or print them', none: 'The doctor has not sent you a prescription yet.', isNew: 'New', newOne: (n) => (n === 1 ? 'You have a new prescription.' : `You have ${n} new prescriptions.`), issued: 'Issued', from: 'by', replaced: 'Replaced by a newer version', revision: 'version', view: 'View', close: 'Close', download: 'Download PDF', print: 'Print', offline: 'Prescriptions need the clinic server.' },
  ar: { title: 'وصفاتي الطبية', hint: 'الوصفات التي أرسلها لك الطبيب – اعرضها أو حمّلها أو اطبعها', none: 'لم يرسل لك الطبيب وصفة طبية بعد.', isNew: 'جديدة', newOne: (n) => (n === 1 ? 'لديك وصفة طبية جديدة.' : `لديك وصفات طبية جديدة (${n}).`), issued: 'تاريخ الإصدار', from: 'من', replaced: 'حلّت محلها نسخة أحدث', revision: 'نسخة', view: 'عرض', close: 'إغلاق', download: 'تحميل PDF', print: 'طباعة', offline: 'الوصفات تحتاج إلى خادم العيادة.' },
  de: { title: 'Meine Rezepte', hint: 'Rezepte, die Ihnen der Arzt gesendet hat – ansehen, herunterladen oder drucken', none: 'Der Arzt hat Ihnen noch kein Rezept gesendet.', isNew: 'Neu', newOne: (n) => (n === 1 ? 'Sie haben ein neues Rezept.' : `Sie haben ${n} neue Rezepte.`), issued: 'Ausgestellt', from: 'von', replaced: 'Durch eine neuere Version ersetzt', revision: 'Version', view: 'Ansehen', close: 'Schließen', download: 'PDF herunterladen', print: 'Drucken', offline: 'Rezepte benötigen den Server der Klinik.' },
  it: { title: 'Le mie ricette', hint: 'Le ricette inviate dal medico – da vedere, scaricare o stampare', none: 'Il medico non le ha ancora inviato una ricetta.', isNew: 'Nuova', newOne: (n) => (n === 1 ? 'Ha una nuova ricetta.' : `Ha ${n} nuove ricette.`), issued: 'Emessa', from: 'da', replaced: 'Sostituita da una versione più recente', revision: 'versione', view: 'Vedi', close: 'Chiudi', download: 'Scarica PDF', print: 'Stampa', offline: 'Le ricette richiedono il server della clinica.' },
  ru: { title: 'Мои рецепты', hint: 'Рецепты, которые прислал врач, – посмотреть, скачать или распечатать', none: 'Врач ещё не прислал вам рецепт.', isNew: 'Новый', newOne: (n) => (n === 1 ? 'У вас новый рецепт.' : `Новых рецептов: ${n}.`), issued: 'Выдан', from: 'врач', replaced: 'Заменён более новой версией', revision: 'версия', view: 'Посмотреть', close: 'Закрыть', download: 'Скачать PDF', print: 'Печать', offline: 'Для рецептов нужен сервер клиники.' },
  pl: { title: 'Moje recepty', hint: 'Recepty wysłane przez lekarza – obejrzyj, pobierz lub wydrukuj', none: 'Lekarz nie wysłał Ci jeszcze recepty.', isNew: 'Nowa', newOne: (n) => (n === 1 ? 'Masz nową receptę.' : `Nowe recepty: ${n}.`), issued: 'Wystawiono', from: 'przez', replaced: 'Zastąpiona nowszą wersją', revision: 'wersja', view: 'Zobacz', close: 'Zamknij', download: 'Pobierz PDF', print: 'Drukuj', offline: 'Recepty wymagają serwera kliniki.' },
};

/** The prescriptions the doctor sent to this person ([] until loaded or without a server). Loaded again every 30 seconds. */
export function useMyPrescriptions(patientId, enabled) {
  const [loaded, setLoaded] = useState({ patientId: null, list: [] });
  const active = enabled && patientId != null && isBackendEnabled();
  const reload = useCallback(async () => {
    if (!active) return;
    try {
      const list = await apiFetch('/api/patients/me/prescriptions');
      setLoaded({ patientId, list: Array.isArray(list) ? list : [] });
    } catch {
      // the next refresh tries again
    }
  }, [active, patientId]);
  useEffect(() => {
    reload();
    const timer = setInterval(reload, 30000);
    return () => clearInterval(timer);
  }, [reload]);
  return [active && loaded.patientId === patientId ? loaded.list : [], reload];
}

/** View, download and print. Only what the doctor sent – never drafts, warnings or suspected diagnoses (the server decides). */
export default function MyPrescriptions({ prescriptions, onViewed, lang = 'en', locale }) {
  const t = PRESCRIPTION_TEXT[lang] || PRESCRIPTION_TEXT.en;
  const [open, setOpen] = useState(null); // { id, html }
  const [error, setError] = useState('');
  const frame = useRef(null);
  const day = (iso) => new Date(iso).toLocaleDateString(locale, { day: 'numeric', month: 'long', year: 'numeric' });

  const view = async (p) => {
    setError('');
    try {
      setOpen({ id: p.id, html: await fetchFile(`/api/patients/me/prescriptions/${p.id}/html`, 'text') });
      onViewed();
    } catch (e) {
      setError(e.message);
    }
  };
  const download = async (p) => {
    setError('');
    try {
      const url = URL.createObjectURL(await fetchFile(`/api/patients/me/prescriptions/${p.id}/pdf`, 'blob'));
      const link = document.createElement('a');
      link.href = url;
      link.download = `${p.number}-r${p.revision}.pdf`;
      link.click();
      setTimeout(() => URL.revokeObjectURL(url), 10000);
      onViewed();
    } catch (e) {
      setError(e.message);
    }
  };

  if (!isBackendEnabled()) return <p className="portal-empty">{t.offline}</p>;
  if (prescriptions.length === 0) return <p className="portal-empty">{t.none}</p>;
  return (
    <div className="portal-rx">
      {error && <p className="portal-notice is-error" role="alert">{error}</p>}
      <ul>
        {prescriptions.map((p) => (
          <li key={p.id} className={p.replaced ? 'is-replaced' : undefined}>
            <div>
              <strong dir="ltr">{p.number}{p.revision > 1 && ` · ${t.revision} ${p.revision}`}</strong>
              {p.isNew && <span className="badge badge-info">{t.isNew}</span>}
              <small>{t.issued} {day(p.issuedAt)} {t.from} {p.doctorName}</small>
              {p.replaced && <small>{t.replaced}</small>}
            </div>
            <div className="portal-rx-actions">
              <button type="button" className="btn btn-primary btn-sm" onClick={() => (open?.id === p.id ? setOpen(null) : view(p))}>{open?.id === p.id ? t.close : t.view}</button>
              <button type="button" className="btn btn-outline btn-sm" onClick={() => download(p)}>{t.download}</button>
              {open?.id === p.id && <button type="button" className="btn btn-outline btn-sm" onClick={() => frame.current?.contentWindow?.print()}>{t.print}</button>}
            </div>
            {open?.id === p.id && <iframe ref={frame} title={p.number} sandbox="allow-same-origin allow-modals" srcDoc={open.html} />}
          </li>
        ))}
      </ul>
    </div>
  );
}
