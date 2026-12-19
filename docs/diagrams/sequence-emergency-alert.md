# Sequence diagram – Emergency alert with nurse review (owner: Salma)

The doctor only **receives** emergencies. A nurse's report goes straight to the doctor;
a patient's or guest's report is first checked by the nurse on duty.

```mermaid
sequenceDiagram
    autonumber
    actor P as Patient / guest
    actor N as Nurse
    participant F as EmergencyReportForm
    participant API as EmergencyController
    participant DB as PostgreSQL
    actor D as Doctor

    P->>F: type + location (mandatory), description, phone
    F->>API: POST /api/emergencies (patient) or /public (guest)
    API->>DB: INSERT emergency_alert (status PENDING_REVIEW, reporter_patient_id)
    API-->>F: 201 Created
    F-->>P: "Your report was sent to the nurse on duty"
    loop every 5 seconds + on change
        N->>API: GET /api/emergencies/pending-review
    end
    API-->>N: yellow banner "patient reports to review"

    alt the nurse approves
        N->>API: PATCH /api/emergencies/{id}/approve
        API->>DB: status = SENT, reviewed_by, reviewed_at
        D->>API: GET /api/emergencies/active
        API-->>D: red banner on every page
        D->>API: PATCH …/advance (ACKNOWLEDGED → ON_THE_WAY → COMPLETED)
        API->>DB: status + time of every step
    else not an emergency
        N->>API: PATCH /api/emergencies/{id}/decline {advice}
        API->>DB: status = DECLINED, nurse_advice, reviewed_by, reviewed_at
        P->>API: GET /api/emergencies/mine
        API-->>P: "What to do – from Nurse …" + the advice
    end

    Note over N,D: A nurse's own report: POST /api/emergencies → status SENT → straight to the doctor
```
