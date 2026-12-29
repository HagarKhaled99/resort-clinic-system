import { useEffect, useRef } from 'react';
import './PrintDialog.css';

/**
 * A finished A4 document in a window: look at it, then print it (or save it as PDF in the print window).
 * html = the whole document, null while it loads. The frame runs no scripts: the document is only shown and printed.
 */
export default function PrintDialog({ title, html, error = '', printLabel = 'Print', onClose, children }) {
  const frame = useRef(null);
  const closeButton = useRef(null);
  const close = useRef(onClose);
  close.current = onClose;
  useEffect(() => {
    closeButton.current?.focus();
    const onKey = (e) => e.key === 'Escape' && close.current();
    document.addEventListener('keydown', onKey);
    return () => document.removeEventListener('keydown', onKey);
  }, []);

  return (
    <div className="print-backdrop">
      <div className="print-dialog" role="dialog" aria-modal="true" aria-label={title}>
        <div className="print-head">
          <h3>{title}</h3>
          <button type="button" className="btn btn-outline btn-sm" ref={closeButton} onClick={onClose}>Close</button>
        </div>
        {error && <p className="print-error" role="alert">{error}</p>}
        {!html && !error && <p>Loading…</p>}
        {html && <iframe ref={frame} title={`${title} document`} className="print-frame" sandbox="allow-same-origin allow-modals" srcDoc={html} />}
        <div className="print-actions">
          {children}
          <button type="button" className="btn btn-primary" disabled={!html} onClick={() => frame.current?.contentWindow?.print()}>{printLabel}</button>
        </div>
      </div>
    </div>
  );
}
