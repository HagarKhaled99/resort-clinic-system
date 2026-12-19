import React from "react";
import { DECLINED, WAITING_FOR_NURSE, getReportsOfPatient } from "../../utils/emergencyStorage";
import "./Emergency.css";
import useClinicData from "../../utils/useClinicData";

const STATUS_TEXT = {
  [WAITING_FOR_NURSE]: "The nurse on duty is checking your report now.",
  Sent: "The nurse sent your report to the doctor.",
  Acknowledged: "The doctor has seen your report.",
  "On the Way": "The doctor is on the way to you.",
  Completed: "Completed.",
};

/**
 * A patient's own emergency reports (owner: Salma) – used on the Emergency page and in the patient portal.
 * Shows the status and, when the nurse declined the report, her advice on what to do.
 */
function MyEmergencyReports({ patientId, text, typeLabels = {} }) {
  useClinicData(); // backend on: draw again when new data arrives from the database
  const reports = getReportsOfPatient(patientId);
  if (reports.length === 0) return null;

  return (
    <section className="emergency-mine" aria-label="My emergency reports">
      <h3>{text?.title || "My reports"}</h3>
      {reports.map((r) => (
        <article key={r.id} className={`card emergency-mine-item ${r.status === DECLINED ? "is-declined" : ""}`}>
          <div className="emergency-alert-item-heading">
            <strong>{typeLabels[r.type] || r.type}</strong>
            <span className={`badge ${r.status === DECLINED ? "badge-warning" : r.status === "Completed" ? "badge-success" : "badge-info"}`}>
              {r.status === DECLINED ? (text?.answered || "Answered by the nurse") : r.status}
            </span>
          </div>
          <p className="emergency-alert-detail">{r.location} · {r.date} {r.time}</p>
          {r.status === DECLINED ? (
            <div className="emergency-advice" role="note">
              <strong>{text ? text.whatToDo(r.reviewedBy || text.theNurse) : `What to do – from ${r.reviewedBy || "the nurse"}:`}</strong>
              <p>{r.nurseAdvice}</p>
            </div>
          ) : (
            <p className="emergency-alert-detail">{text?.status?.[r.status] || STATUS_TEXT[r.status]}</p>
          )}
        </article>
      ))}
    </section>
  );
}

export default MyEmergencyReports;
