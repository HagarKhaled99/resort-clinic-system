// =============================================================
//  Guest health questions (owner: Hagar). The backend answers ONLY from trusted sources (IFRC First Aid
//  Guidelines 2025, MedlinePlus, CDC Yellow Book) with Gemini – the key stays on the server (docs/AI-FEATURES.md).
//  Nothing is stored: the conversation only lives in this browser tab.
// =============================================================
import { apiFetch, isBackendEnabled } from './api';

export const chatAvailable = () => isBackendEnabled();

/** -> { status: 'answered'|'not_found'|'needs_doctor', answer, urgency: 'none'|'clinic'|'emergency', sources: [{title, publisher, section, url}] } */
export function askHealthQuestion({ question, language, history = [] }) {
  return apiFetch('/api/health-chat', { method: 'POST', body: { question, language, history } });
}

/** The last turns of the conversation (for short follow-up questions such as "and for a child?"). */
export const historyOf = (messages) => messages
  .filter((m) => m.role === 'user' || (m.role === 'assistant' && m.answer))
  .slice(-4)
  .map((m) => ({ role: m.role, text: m.role === 'user' ? m.text : m.answer }));

/** -> { ready, sources: [{ name, publisher, url, licence }] } – the trusted sources the server answers from. */
export function getHealthChatStatus() {
  return apiFetch('/api/health-chat');
}
