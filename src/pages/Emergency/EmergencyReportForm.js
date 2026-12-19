import React, { useState } from "react";
import { EMERGENCY_TYPES, readIncidentPhoto, reportEmergency } from "../../utils/emergencyStorage";
import { CameraIcon } from "../../components/Icons";
import "./Emergency.css";

/**
 * The emergency report form (owner: Salma). Nurse reports go to the doctor; patient and guest
 * reports go to the nurse first (she approves or answers them). Used in three places:
 *  - Emergency page (nurse / doctor / patient)
 *  - Patient portal (patient)                    – Hagar's page
 *  - Login page "Report an emergency" (guest)    – Hagar's page
 *
 * Props:
 *   reporter  { name, role, patientId }  role: 'nurse' | 'doctor' | 'patient' | 'guest'
 *   onSent(alert)                        called after a successful report
 *   showPhone                            ask for an optional phone number (patients / guests)
 *   submitLabel                          button text
 *   text                                 translated labels (patient portal languages); English by default
 *
 * Patients and guests must add a photo of the incident (taken with the phone camera or uploaded);
 * the nurse sees it when she reviews the report. Staff reports need no photo.
 */
const ENGLISH = {
  type: "Emergency Type", selectType: "Select type", location: "Location",
  locationPlaceholder: "Hotel, room or area (e.g. Sunrise Resort, main pool)",
  description: "Description", descriptionPlaceholder: "What happened? Is the person conscious and breathing?",
  photo: "Photo of the incident", takePhoto: "Take or upload a photo",
  photoHint: "Use your phone camera, or choose a photo you already took", removePhoto: "Remove photo",
  phone: "Phone number (optional)", phonePlaceholder: "So the clinic can call you back", sending: "Sending…",
  typeMissing: "Choose the type of emergency.", locationMissing: "Enter the location (hotel, room or area).",
  photoMissing: "Please take or upload a photo of the incident.",
  sentToNurse: "Your report was sent to the nurse on duty. She checks it now and alerts the doctor or tells you what to do.",
  types: {},
};

function EmergencyReportForm({ reporter, onSent, showPhone = false, submitLabel = "Send Alert to Doctor", text = ENGLISH }) {
  const t = { ...ENGLISH, ...text };
  const [type, setType] = useState("");
  const [location, setLocation] = useState("");
  const [description, setDescription] = useState("");
  const [phone, setPhone] = useState("");
  const [photo, setPhoto] = useState("");
  const [photoError, setPhotoError] = useState("");
  // key = one of the texts in `t` (shown in the language chosen NOW, also after switching); text = fixed text
  const [message, setMessage] = useState({ key: "", text: "", kind: "" });
  const messageText = message.key ? t[message.key] : message.text;
  const [sending, setSending] = useState(false);

  const role = reporter?.role || "guest";
  const needsPhoto = role === "patient" || role === "guest";

  async function choosePhoto(event) {
    const file = event.target.files?.[0];
    event.target.value = ""; // the same file can be chosen again after "Remove"
    if (!file) return;
    setPhotoError("");
    const result = await readIncidentPhoto(file);
    if (result.ok) setPhoto(result.photo);
    else setPhotoError(result.message);
  }

  async function handleSubmit(event) {
    event.preventDefault();
    // checked here first, so the message is in the patient's language
    const missing = !type ? "typeMissing" : !location.trim() ? "locationMissing" : needsPhoto && !photo ? "photoMissing" : "";
    if (missing) {
      setMessage({ key: missing, kind: "error" });
      return;
    }
    setSending(true);
    const result = await reportEmergency({
      type,
      location,
      description,
      phone,
      photo,
      reportedBy: reporter?.name || "Guest",
      reporterRole: reporter?.role || "guest",
      reporterPatientId: reporter?.patientId ?? null,
    });
    setSending(false);

    if (!result.ok) {
      setMessage({ text: result.message, kind: "error" });
      return;
    }
    setType("");
    setLocation("");
    setDescription("");
    setPhone("");
    setPhoto("");
    const toNurse = result.alert.reportedByPatient;
    setMessage(result.warning
      ? { text: result.warning, kind: "error" }
      : { key: toNurse ? "sentToNurse" : "", text: "Emergency alert sent to the doctor.", kind: "success" });
    if (onSent) onSent(result.alert);
  }

  return (
    <form className="card emergency-form" onSubmit={handleSubmit} noValidate>
      <label className="emergency-field">
        {t.type} <span className="required">*</span>
        <span className="emergency-select-wrap">
          <span className="emergency-field-icon" aria-hidden="true">⚠</span>
          <select value={type} onChange={(e) => setType(e.target.value)} aria-label="Emergency type">
            <option value="">{t.selectType}</option>
            {EMERGENCY_TYPES.map((value) => (
              <option key={value} value={value}>{t.types[value] || value}</option>
            ))}
          </select>
        </span>
      </label>

      <label className="emergency-field">
        {t.location} <span className="required">*</span>
        <span className="emergency-input-wrap">
          <span className="emergency-field-icon" aria-hidden="true">⌖</span>
          <input
            value={location}
            onChange={(e) => setLocation(e.target.value)}
            placeholder={t.locationPlaceholder}
            aria-label="Location"
          />
        </span>
      </label>

      <label className="emergency-field">
        {t.description}
        <textarea
          value={description}
          onChange={(e) => setDescription(e.target.value)}
          placeholder={t.descriptionPlaceholder}
          rows="4"
          aria-label="Description"
        />
      </label>

      {needsPhoto && (
        <div className="emergency-field">
          <span>{t.photo} <span className="required">*</span></span>
          {photo ? (
            <div className="emergency-photo-preview">
              <img src={photo} alt="The incident" />
              <button type="button" className="btn btn-outline btn-sm" onClick={() => setPhoto("")}>{t.removePhoto}</button>
            </div>
          ) : (
            <label className="emergency-photo-pick">
              <CameraIcon size={22} />
              <span>
                <strong>{t.takePhoto}</strong>
                <small>{t.photoHint}</small>
              </span>
              <input type="file" accept="image/*" onChange={choosePhoto} aria-label="Photo of the incident" />
            </label>
          )}
          {photoError && <p className="emergency-message is-error" role="alert">{text?.photoProblem || photoError}</p>}
        </div>
      )}

      {showPhone && (
        <label className="emergency-field">
          {t.phone}
          <span className="emergency-input-wrap">
            <span className="emergency-field-icon" aria-hidden="true">☏</span>
            <input
              type="tel"
              value={phone}
              onChange={(e) => setPhone(e.target.value)}
              placeholder={t.phonePlaceholder}
              aria-label="Phone number"
            />
          </span>
        </label>
      )}

      {messageText && (
        <p className={`emergency-message ${message.kind === "error" ? "is-error" : ""}`} role="status">
          {messageText}
        </p>
      )}

      <button className="btn btn-danger emergency-send-button" type="submit" disabled={sending}>
        <span aria-hidden="true">➤</span>
        {sending ? t.sending : submitLabel}
      </button>
    </form>
  );
}

export default EmergencyReportForm;
