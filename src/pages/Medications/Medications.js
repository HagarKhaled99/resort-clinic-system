import React, { useEffect, useRef, useState } from "react";
import "./Medications.css";
import { searchMedicines } from "./medicineApi";
import { getCurrentUser, isNurse } from "../../utils/auth";
import {
  MEDICATION_TYPES,
  getBatchesFor,
  getInventoryRows,
  getMedications,
  getStockMovements,
  receiveStock,
  removeBatch as removeStockBatch,
} from "../../utils/medicationStore";
import useClinicData from "../../utils/useClinicData";

const NEW_BATCH = "__new__";

function formatExpiry(expiry) {
  if (!expiry) return "—";
  const [year, month] = expiry.split("-");
  return new Date(Number(year), Number(month) - 1, 1).toLocaleDateString("en-GB", {
    month: "short",
    year: "numeric",
  });
}

const emptyForm = {
  name: "",
  type: "",
  batchChoice: "",
  newBatchNumber: "",
  quantity: "",
  minQuantity: "",
  expiry: "",
};

function Medications() {
  const user = getCurrentUser();
  const canEditStock = isNurse(); // role table: nurse adds/adjusts stock, doctor views
  const [, setVersion] = useState(0); // bump to re-read the store after a change
  useClinicData(); // backend on: draw again when the stock arrives from the database
  const [saving, setSaving] = useState(false);
  const [search, setSearch] = useState("");
  const [filter, setFilter] = useState("All");
  const [showForm, setShowForm] = useState(false);
  const [form, setForm] = useState(emptyForm);
  const [message, setMessage] = useState({ text: "", kind: "" });

  // RxNav medicine suggestions
  const [suggestions, setSuggestions] = useState([]);
  const [isSearching, setIsSearching] = useState(false);
  const skipNextSearch = useRef(false);

  const refresh = () => setVersion((v) => v + 1);

  useEffect(() => {
    let active = true;
    if (skipNextSearch.current) {
      skipNextSearch.current = false;
      return undefined;
    }
    if (form.name.trim().length < 2) {
      setSuggestions([]);
      setIsSearching(false);
      return undefined;
    }
    const timer = setTimeout(async () => {
      setIsSearching(true);
      const results = await searchMedicines(form.name);
      if (active) {
        setSuggestions(results);
        setIsSearching(false);
      }
    }, 300);
    return () => {
      active = false;
      clearTimeout(timer);
    };
  }, [form.name]);

  const rows = getInventoryRows();
  const movements = getStockMovements().slice(0, 8);
  const medicineCount = getMedications().length;

  // Existing batches of the medicine typed in the form (TA comment 6: batch as check boxes)
  const existingBatches = getBatchesFor(form.name);
  const existingMedicine = getMedications().find(
    (m) => m.name.toLowerCase() === form.name.trim().toLowerCase()
  );

  const set = (field, value) => setForm((f) => ({ ...f, [field]: value }));

  function selectMedicine(medicine) {
    skipNextSearch.current = true;
    set("name", medicine);
    setSuggestions([]);
    setIsSearching(false);
  }

  function chooseBatch(choice) {
    const batch = existingBatches.find((b) => String(b.id) === choice);
    setForm((f) => ({
      ...f,
      batchChoice: f.batchChoice === choice ? "" : choice,
      expiry: batch ? batch.expiry : f.batchChoice === NEW_BATCH ? f.expiry : "",
    }));
  }

  const stats = {
    total: medicineCount,
    units: rows.reduce((sum, r) => sum + Number(r.quantity), 0),
    low: new Set(rows.filter((r) => r.status === "Low Stock").map((r) => r.medicationId)).size,
    expiring: rows.filter((r) => r.status === "Expiring Soon" || r.status === "Expired").length,
  };

  const filteredRows = rows.filter((row) => {
    const q = search.toLowerCase();
    const matchesSearch =
      row.name.toLowerCase().includes(q) ||
      row.type.toLowerCase().includes(q) ||
      row.batch.toLowerCase().includes(q);
    return matchesSearch && (filter === "All" || row.status === filter);
  });

  async function handleSubmit(event) {
    event.preventDefault();
    const chosenBatch = existingBatches.find((b) => String(b.id) === form.batchChoice);
    setSaving(true);
    const result = await receiveStock({
      name: form.name,
      type: existingMedicine ? existingMedicine.type : form.type,
      batchNumber: chosenBatch ? chosenBatch.batchNumber : form.newBatchNumber,
      quantity: form.quantity,
      minQuantity: form.minQuantity,
      expiry: form.expiry,
      user: user?.name,
    });
    setSaving(false);
    setMessage({ text: result.message, kind: result.ok ? "success" : "error" });
    if (!result.ok) return;

    setForm(emptyForm);
    setSuggestions([]);
    setShowForm(false);
    setFilter("All");
    setSearch("");
    refresh();
  }

  async function removeBatch(row) {
    if (!window.confirm(`Remove batch ${row.batch} of ${row.name} from stock?`)) return;
    const result = await removeStockBatch(row.id, { user: user?.name, reason: row.status === "Expired" ? "Disposed (expired)" : "Removed" });
    setMessage({ text: result.message, kind: result.ok ? "success" : "error" });
    refresh();
  }

  const filters = ["All", "Valid", "Low Stock", "Expiring Soon", "Expired"];
  const newBatchChosen = form.batchChoice === NEW_BATCH || (!existingMedicine && form.name.trim());

  return (
    <section className="medications-page">
      <div className="medications-hero">
        <div>
          <h2>Medication Inventory</h2>
          <p className="medications-subtitle">
            One stock for the whole clinic: prescriptions in a visit take units out automatically.
          </p>
        </div>

        {canEditStock && (
          <button
            className="btn btn-primary medications-add-button"
            onClick={() => {
              setShowForm((current) => !current);
              setMessage({ text: "", kind: "" });
            }}
          >
            <span aria-hidden="true">＋</span> Add Medication
          </button>
        )}
      </div>

      {message.text && (
        <p className={`medications-message ${message.kind === "error" ? "is-error" : ""}`} role="status">
          <span aria-hidden="true">{message.kind === "error" ? "!" : "✓"}</span> {message.text}
        </p>
      )}

      <div className="medication-stats">
        <article className="medication-stat-card">
          <span className="medication-stat-icon ocean">✚</span>
          <div><p>Total medicines</p><strong>{stats.total}</strong><span>Different items</span></div>
        </article>
        <article className="medication-stat-card">
          <span className="medication-stat-icon teal">▤</span>
          <div><p>Total units</p><strong>{stats.units}</strong><span>Units in stock</span></div>
        </article>
        <article className="medication-stat-card">
          <span className="medication-stat-icon amber">!</span>
          <div><p>Low stock</p><strong>{stats.low}</strong><span>Below the minimum</span></div>
        </article>
        <article className="medication-stat-card">
          <span className="medication-stat-icon coral">◷</span>
          <div><p>Expiry alerts</p><strong>{stats.expiring}</strong><span>Expired or within 6 months</span></div>
        </article>
      </div>

      {showForm && canEditStock && (
        <form className="card medication-form" onSubmit={handleSubmit} noValidate>
          <div className="medication-form-heading">
            <div>
              <h3>Add a medication</h3>
              <p>New medicine, a new batch of an existing medicine, or more units of an existing batch.</p>
            </div>
            <button type="button" className="medication-close-button" onClick={() => setShowForm(false)} aria-label="Close form">
              ×
            </button>
          </div>

          <div className="medication-form-grid">
            <label>
              Medication name
              <input
                value={form.name}
                onChange={(e) => setForm({ ...form, name: e.target.value, batchChoice: "", expiry: "" })}
                placeholder="e.g. Paracetamol 500mg"
                autoComplete="off"
              />
              {isSearching && <small>Searching medicines...</small>}
              {suggestions.length > 0 && (
                <div className="medicine-suggestions" role="listbox" aria-label="Medicine suggestions">
                  {suggestions.map((medicine, index) => (
                    <button key={`${medicine}-${index}`} type="button" className="medicine-suggestion-item"
                            onClick={() => selectMedicine(medicine)}>
                      {medicine}
                    </button>
                  ))}
                </div>
              )}
            </label>

            <label>
              Quantity (units)
              <input type="number" min="1" step="1" value={form.quantity}
                     onChange={(e) => set("quantity", e.target.value)} placeholder="Enter quantity" />
            </label>

            <label>
              Minimum stock
              <input type="number" min="0" step="1" value={form.minQuantity}
                     onChange={(e) => set("minQuantity", e.target.value)}
                     placeholder={existingMedicine ? `Now ${existingMedicine.minQuantity}` : "e.g. 20"} />
            </label>

            <label>
              Expiry month
              <input type="month" value={form.expiry} onChange={(e) => set("expiry", e.target.value)}
                     disabled={Boolean(form.batchChoice) && form.batchChoice !== NEW_BATCH} aria-label="Expiry month" />
            </label>
          </div>

          <fieldset className="medication-checks">
            <legend>Type {existingMedicine && <small>(already set: {existingMedicine.type})</small>}</legend>
            {MEDICATION_TYPES.map((t) => (
              <label key={t} className="medication-check">
                <input
                  type="checkbox"
                  checked={(existingMedicine ? existingMedicine.type : form.type) === t}
                  disabled={Boolean(existingMedicine)}
                  onChange={() => set("type", form.type === t ? "" : t)}
                />
                {t}
              </label>
            ))}
          </fieldset>

          <fieldset className="medication-checks">
            <legend>Batch</legend>
            {existingBatches.map((b) => (
              <label key={b.id} className="medication-check">
                <input type="checkbox" checked={form.batchChoice === String(b.id)} onChange={() => chooseBatch(String(b.id))} />
                {b.batchNumber} <small>({b.quantity} units · exp. {formatExpiry(b.expiry)})</small>
              </label>
            ))}
            <label className="medication-check">
              <input
                type="checkbox"
                checked={Boolean(newBatchChosen)}
                onChange={() => chooseBatch(NEW_BATCH)}
                disabled={!existingMedicine}
              />
              New batch
            </label>
            {newBatchChosen && (
              <input className="medication-batch-input" value={form.newBatchNumber}
                     onChange={(e) => set("newBatchNumber", e.target.value)}
                     placeholder="New batch number, e.g. PAR-003" aria-label="New batch number" />
            )}
          </fieldset>

          <div className="medication-form-actions">
            <button type="submit" className="btn btn-primary" disabled={saving}>{saving ? "Saving…" : "Save Medication"}</button>
            <button type="button" className="btn btn-outline" onClick={() => setShowForm(false)}>Cancel</button>
          </div>
        </form>
      )}

      <div className="card medication-table-card">
        <div className="medication-table-toolbar">
          <div>
            <h3>Stock overview</h3>
            <p>One row per batch. Earliest expiry is dispensed first.</p>
          </div>
          <label className="medication-search">
            <span aria-hidden="true">⌕</span>
            <input value={search} onChange={(e) => setSearch(e.target.value)}
                   placeholder="Search medicines..." aria-label="Search medicines" />
          </label>
        </div>

        <div className="medication-filters" aria-label="Filter medications">
          {filters.map((status) => (
            <button key={status} type="button"
                    className={`medication-filter ${filter === status ? "selected" : ""}`}
                    onClick={() => setFilter(status)} aria-pressed={filter === status}>
              {status}
              <span>{status === "All" ? rows.length : rows.filter((r) => r.status === status).length}</span>
            </button>
          ))}
        </div>

        <div className="medication-table-wrapper">
          <table className="medication-table">
            <thead>
              <tr>
                <th>Medication</th><th>Type</th><th>Batch</th><th>Quantity</th>
                <th>Min Stock</th><th>Expiry date</th><th>Stock status</th>
                {canEditStock && <th>Action</th>}
              </tr>
            </thead>
            <tbody>
              {filteredRows.map((row) => (
                <tr key={row.id}>
                  <td>
                    <span className="medication-name">
                      <span className="medication-pill-icon" aria-hidden="true">◈</span>
                      <span><strong>{row.name}</strong><small>{row.totalQuantity} units in total</small></span>
                    </span>
                  </td>
                  <td>{row.type}</td>
                  <td>{row.batch}</td>
                  <td>
                    <strong className="medication-quantity">{row.quantity}</strong>
                    <span className="medication-units"> units</span>
                  </td>
                  <td>{row.minQuantity}</td>
                  <td>{formatExpiry(row.expiry)}</td>
                  <td>
                    <span className={`medication-status ${row.status.toLowerCase().replace(/\s+/g, "-")}`}>
                      <span aria-hidden="true">●</span> {row.status}
                    </span>
                  </td>
                  {canEditStock && (
                    <td>
                      <button type="button" className="medication-delete" onClick={() => removeBatch(row)}
                              aria-label={`Remove ${row.name} batch ${row.batch}`} title="Remove batch from stock">
                        ×
                      </button>
                    </td>
                  )}
                </tr>
              ))}
              {filteredRows.length === 0 && (
                <tr>
                  <td colSpan="8" className="medication-empty">
                    <span aria-hidden="true">⌕</span>
                    <strong>No medications found</strong>
                    <p>Try a different search or stock filter.</p>
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>

        <div className="medication-table-footer">
          <span>Showing {filteredRows.length} of {rows.length} batches</span>
        </div>
      </div>

      <div className="card medication-table-card">
        <div className="medication-table-toolbar">
          <div>
            <h3>Recent stock movements</h3>
            <p>Received, dispensed (from prescriptions) and adjusted – with date and user.</p>
          </div>
        </div>
        {movements.length === 0 ? (
          <p className="medication-empty-movements">No stock movements yet.</p>
        ) : (
          <div className="medication-table-wrapper">
            <table className="medication-table">
              <thead>
                <tr><th>When</th><th>Type</th><th>Medication</th><th>Batch</th><th>Units</th><th>By</th></tr>
              </thead>
              <tbody>
                {movements.map((m) => (
                  <tr key={m.id}>
                    <td>{new Date(m.at).toLocaleString("en-GB", { dateStyle: "short", timeStyle: "short" })}</td>
                    <td>{m.type}</td>
                    <td>{m.medication}</td>
                    <td>{m.batchNumber}</td>
                    <td>{m.quantity > 0 ? `+${m.quantity}` : m.quantity}</td>
                    <td>{m.user || "-"}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </section>
  );
}

export default Medications;
