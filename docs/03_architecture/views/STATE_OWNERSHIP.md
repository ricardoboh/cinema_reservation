# G3 — State Transition Ownership View

**Team:** Deadlock  
**Domain:** Cinema Seat Reservation System  
**View Purpose:** Mapping Reservation Lifecycle Transitions to Single Decision Owners and System Guards

---

## 1. Statechart Diagram (Mermaid)

```mermaid
stateDiagram-v2
    [*] --> DRAFT: Create / Reservation Management
    
    DRAFT --> CONFIRMED: Confirm [No Approval Required] / Reservation Management
    DRAFT --> PENDING_APPROVAL: Confirm [Approval Required] / Reservation Management
    DRAFT --> CANCELLED: Owner Cancel [Before Screening] / Reservation Management
    
    CONFIRMED --> CANCELLED: Owner Cancel [Before Screening] / Reservation Management
    
    PENDING_APPROVAL --> CONFIRMED: Authorized Approve / Reservation Management
    PENDING_APPROVAL --> REJECTED: Authorized Reject / Reservation Management
    PENDING_APPROVAL --> EXPIRED: Deadline Reached / Reservation Management
    PENDING_APPROVAL --> CANCELLED: Owner Cancel / Reservation Management

    note right of PENDING_APPROVAL
        C09: if approvalDeadline is missing on a legacy row,
        the first locked reconciliation expires it at observedAt.
    end note

```

---

## 2. Transition Guard & Decision Ownership Table

| Source State $\rightarrow$ Target State | Decision Owner | Triggering Actor / Source | Required System Guards & Atomic Side Effects |
| --- | --- | --- | --- |
| **$[*] \rightarrow$ `DRAFT**` | Reservation Management | Registered User via `POST /reservations` | Valid user/screening/seats; $t_{\text{current}} \le t_{\text{start}} - 15\text{m}$ (BR-03). Persists non-blocking draft. |
| **`DRAFT` $\rightarrow$ `CONFIRMED**` | Reservation Management | Reservation Owner via `POST /reservations/{id}/confirm` | Owner match; state is `DRAFT`; $t_{\text{current}} < t_{\text{start}}$; no selected seat requires approval. AS-IS service conflict query under the screening lock; durable DB allocation table is TO-BE in ADR-01. Publishes a response event; the current AFTER_COMMIT listener logs it (no durable outbox). |
| **`DRAFT` $\rightarrow$ `PENDING_APPROVAL**` | Reservation Management | Reservation Owner via `POST /reservations/{id}/confirm` | Same ownership/time/conflict guards; at least one seat requires approval (VIP). Service acquires holds atomically under the screening lock; assigns `approvalDeadline` (BR-08). |
| **`PENDING_APPROVAL` $\rightarrow$ `CONFIRMED**` | Reservation Management | Authorized Approver via `POST /reservations/{id}/approval` | Approver authority over target seats (BR-07); state is `PENDING_APPROVAL`; $t_{\text{current}} < \text{deadline}$. Holds converted in place. Publishes a response event; the current AFTER_COMMIT listener logs it (no durable outbox). |
| **`PENDING_APPROVAL` $\rightarrow$ `REJECTED**` | Reservation Management | Authorized Approver via `POST /reservations/{id}/approval` | Same pending/authority/deadline guards. Releases seat allocations; records decision metadata. Publishes a response event; the current AFTER_COMMIT listener logs it (no durable outbox). |
| **`PENDING_APPROVAL` $\rightarrow$ `EXPIRED**` | Reservation Management | Expiration Trigger / System Reconciliation | With a deadline, expires when current time is at or after `approvalDeadline`; with a legacy null deadline, expires at the first locked reconciliation. Releases seat allocations automatically and publishes one response event; the current AFTER_COMMIT listener logs it (no durable outbox). |
| **`DRAFT` / `PENDING` / `CONFIRMED` $\rightarrow$ `CANCELLED**` | Reservation Management | Reservation Owner via `POST /reservations/{id}/cancel` | Owner match; eligible state; $t_{\text{current}} < t_{\text{start}}$ (BR-04). Releases seat allocations if present. Publishes a response event; the current AFTER_COMMIT listener logs it (no durable outbox). |

---

## 3. Terminal State Invariants

* **`CANCELLED`**, **`REJECTED`**, and **`EXPIRED`** are immutable terminal states.
* No outgoing transitions exist from terminal states. Stale commands or late approval attempts on terminal reservations return `HTTP 409 Conflict`.

## 4. AS-IS and TO-BE boundary

The state transitions above describe the current service-mediated ownership model after C09. A pending record without `approvalDeadline` expires on its first locked reconciliation, with `expiredAt` set to the observation time. ADR-02's durable Transactional Outbox is a TO-BE design; current `NotificationService` logs AFTER_COMMIT response events and does not guarantee delivery or retry.
