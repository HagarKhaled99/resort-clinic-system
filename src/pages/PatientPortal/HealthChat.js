import { useEffect, useRef, useState } from 'react';
import { askHealthQuestion, chatAvailable, getHealthChatStatus, historyOf } from '../../utils/healthChatApi';
import { AlertIcon, ArrowRightIcon, CalendarIcon, ChatIcon } from '../../components/Icons';
import './HealthChat.css';

/** An answer from the trusted sources: a short summary, numbered steps, warning signs, next step and sources. */
function BotAnswer({ m, text, onBook, onEmergency, bookLabel, emergencyLabel }) {
  const urgent = m.urgency === 'emergency';
  const steps = m.steps || [];
  const warnings = m.warnings || [];
  // older / simple answers without steps: one line per paragraph
  const summary = m.summary ?? (steps.length ? '' : m.answer);
  return (
    <div className={`chat-card${urgent ? ' is-urgent' : ''}`}>
      {urgent && (
        <div className="chat-alert" role="alert">
          <AlertIcon size={18} />
          <strong>{text.emergencyTitle}</strong>
          <button type="button" className="btn btn-sm chat-btn-danger" onClick={onEmergency}>{emergencyLabel}</button>
        </div>
      )}

      {m.status === 'answered' && (
        <>
          {summary && <p className="chat-summary">{summary}</p>}
          {steps.length > 0 && (
            <div className="chat-block">
              <h4>{text.whatToDo}</h4>
              <ol className="chat-steps">
                {steps.map((s, i) => <li key={i}><span className="chat-step-no" aria-hidden="true">{i + 1}</span><span>{s}</span></li>)}
              </ol>
            </div>
          )}
          {warnings.length > 0 && (
            <div className="chat-warnings">
              <h4><AlertIcon size={15} /> {text.getHelpIf}</h4>
              <ul>{warnings.map((w, i) => <li key={i}>{w}</li>)}</ul>
            </div>
          )}
        </>
      )}
      {m.status === 'not_found' && <p className="chat-summary">{text.notFound}</p>}
      {m.status === 'needs_doctor' && <p className="chat-summary">{text.needsDoctor}</p>}
      {m.status === 'error' && <p className="chat-summary chat-error">{m.error}</p>}

      {m.status !== 'error' && !urgent && (m.urgency === 'clinic' || m.status !== 'answered') && (
        <div className="chat-next">
          {m.urgency === 'clinic' && m.status === 'answered' && <span>{text.clinicTitle}</span>}
          <button type="button" className="btn btn-primary btn-sm" onClick={onBook}>
            <CalendarIcon size={15} /> {bookLabel}
          </button>
        </div>
      )}

      {m.sources?.length > 0 && (
        <div className="chat-sources">
          <span>{text.sources}</span>
          <div className="chat-source-list">
            {m.sources.map((s) => (
              <a key={s.url + s.title} href={s.url} target="_blank" rel="noopener noreferrer" dir="ltr"
                 className="chat-source" title={s.publisher}>{s.title}</a>
            ))}
          </div>
        </div>
      )}
    </div>
  );
}

/**
 * Guest health questions (owner: Hagar). The server answers only from trusted sources (IFRC First Aid Guidelines 2025,
 * MedlinePlus, CDC Yellow Book when added) and adds the sources itself; it never diagnoses or prescribes.
 * "Not found" and "ask the doctor" are fixed texts in the guest's language. Warning signs show the emergency button,
 * "see a doctor" shows the booking button. The conversation is kept by the portal (messages / setMessages) only
 * while the tab is open – nothing is stored.
 */
function HealthChat({ text, lang, messages, setMessages, onBook, onEmergency, bookLabel, emergencyLabel }) {
  const [question, setQuestion] = useState('');
  const [busy, setBusy] = useState(false);
  const [sources, setSources] = useState([]);
  const endRef = useRef(null);
  const online = chatAvailable();

  useEffect(() => {
    if (!online) return;
    getHealthChatStatus().then((s) => setSources(s?.sources || [])).catch(() => {});
  }, [online]);

  useEffect(() => {
    endRef.current?.scrollIntoView?.({ block: 'nearest', behavior: 'smooth' });
  }, [messages, busy]);

  const ask = async (q) => {
    const clean = q.trim();
    if (!clean || busy) return;
    const before = messages;
    setMessages([...before, { role: 'user', text: clean }]);
    setQuestion('');
    setBusy(true);
    try {
      const a = await askHealthQuestion({ question: clean, language: lang, history: historyOf(before) });
      setMessages((m) => [...m, { role: 'assistant', ...a }]);
    } catch (e) {
      setMessages((m) => [...m, { role: 'assistant', status: 'error', error: e.status === 429 ? text.tooMany : text.busy }]);
    } finally {
      setBusy(false);
    }
  };

  const submit = (e) => {
    e.preventDefault();
    ask(question);
  };

  if (!online) return <p className="chat-offline">{text.offline}</p>;

  return (
    <div className="health-chat">
      <div className="chat-head">
        <span className="chat-avatar" aria-hidden="true"><ChatIcon size={22} /></span>
        <div>
          <strong>{text.assistant}</strong>
          <p>{text.intro}</p>
        </div>
      </div>

      <p className="chat-emergency-line">
        <AlertIcon size={16} /> <span>{text.emergencyLine}</span>
        <button type="button" className="btn btn-sm chat-btn-danger" onClick={onEmergency}>{emergencyLabel}</button>
      </p>

      <div className="chat-log" aria-live="polite">
        {messages.length === 0 && (
          <div className="chat-suggestions">
            {text.suggestions.map((s) => (
              <button key={s} type="button" className="chat-suggestion" onClick={() => ask(s)}>
                <span>{s}</span> <ArrowRightIcon size={15} />
              </button>
            ))}
          </div>
        )}
        {messages.map((m, i) => (m.role === 'user' ? (
          <div key={i} className="chat-row is-user">
            <div className="chat-bubble" aria-label={text.you}>{m.text}</div>
          </div>
        ) : (
          <div key={i} className="chat-row is-bot">
            <span className="chat-avatar is-small" aria-hidden="true"><ChatIcon size={16} /></span>
            <BotAnswer m={m} text={text} onBook={onBook} onEmergency={onEmergency}
                       bookLabel={bookLabel} emergencyLabel={emergencyLabel} />
          </div>
        )))}
        {busy && (
          <div className="chat-row is-bot">
            <span className="chat-avatar is-small" aria-hidden="true"><ChatIcon size={16} /></span>
            <p className="chat-thinking" role="status">
              <span className="chat-dots" aria-hidden="true"><i /><i /><i /></span> {text.thinking}
            </p>
          </div>
        )}
        <div ref={endRef} />
      </div>

      <form className="chat-form" onSubmit={submit}>
        <input type="text" value={question} maxLength={500} placeholder={text.placeholder} aria-label={text.placeholder}
               onChange={(e) => setQuestion(e.target.value)} disabled={busy} />
        <button type="submit" className="chat-send" disabled={busy || !question.trim()} aria-label={text.send}>
          <ArrowRightIcon size={20} />
        </button>
      </form>
      {messages.length > 0 && (
        <button type="button" className="chat-new" onClick={() => setMessages([])} disabled={busy}>{text.newChat}</button>
      )}

      {sources.length > 0 && (
        <footer className="chat-footer">
          <strong>{text.trusted}:</strong>
          <ul>
            {sources.map((s) => (
              <li key={s.url}><a href={s.url} target="_blank" rel="noopener noreferrer" dir="ltr">{s.name}</a> – {s.publisher}</li>
            ))}
          </ul>
          <small>{text.sourcesNote}</small>
        </footer>
      )}
    </div>
  );
}

export default HealthChat;
