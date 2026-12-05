# C11 validation plan — preparation only

All participant methods **NOT RUN**. This plan records no participant observations, findings, outcomes or verdicts. Execute a real session only in C12. Product baseline: `bd97bdf559528fe6da0b3d0d3fed23caf74ff2cf` on `docs/swi-final-completion`; this uncommitted plan is additional documentation. Team Deadlock; repository https://github.com/ricardoboh/cinema_reservation. Product: Cinema Reservation System, Phase 1 at that SHA; no separate release version is asserted.

## Shared context — private team material

Intended role: a cinema customer seeking seats for a screening, then managing a change of plans. The purpose is to find an upcoming movie and reserve seats. Use the React web interface at http://127.0.0.1:5173 and the normal [README](../../README.md), especially Start, Management and booking, and H2 and fixtures. Participants may consult it. This is a local university demo: customer 1 and approver 3 are fixture identities, not accounts; no authentication, payment, delivery or ticket generation exists. Account screens are previews. The browser remembers reservation IDs locally, not a server-wide account history; use the same browser throughout a story.

Recruit an adult external person unfamiliar with this application who can use a web browser and reasonably represents a cinema customer. Ask about relevant cinema booking experience and accessibility needs, without collecting unnecessary personal information. A classmate or team acquaintance may act as a proxy if they meet the unfamiliarity condition; record the relationship and relevant experience. One proxy cannot represent all customers or provide formal customer acceptance. Obtain voluntary agreement to observe and record anonymous notes and timings, explain that the product is being assessed rather than the person, participation is optional, they may pause or withdraw, and ask before any recording. Use an arbitrary code such as P01; store consent separately from notes and omit names. Do not record without agreement.

Assistance policy: invite thinking aloud, but do not coach. Allow the README and ordinary interface. If stuck, first ask a neutral question such as “What are you looking for?”; then, only on request or after a prolonged stall, offer the minimum help necessary. Record time, exact words, reason and effect. Technical failure may be repaired by the evaluator, with interruption recorded. Classify assisted completion separately; never silently count it as independent success. Participant can stop at any time.

### Private setup and reset (Windows PowerShell)

Requires JDK 21+, Node 22.12+, npm, Maven dependencies and the H2 jar (Maven package downloads dependencies if necessary). From the repository root, confirm `git rev-parse HEAD` and record any working-tree differences. Use an isolated temporary database, never the default file database. Close other servers on ports 8080 and 5173. Start in separate terminals:

```powershell
# Terminal 1, repository root; choose a NEW empty directory for each reset
$c11dir = Join-Path $env:TEMP ('cinema-c11-session-' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $c11dir | Out-Null
$c11dir | Set-Content "$env:TEMP/cinema-c11-current.txt"
$c11url = 'jdbc:h2:file:' + ($c11dir -replace '\\','/') + '/cinema;AUTO_SERVER=TRUE'
cd backend
.\mvnw.cmd package
java -jar target/cinema-reservation-0.0.1-SNAPSHOT.jar --spring.profiles.active=dev "--spring.datasource.url=$c11url"
```

```powershell
# Terminal 2, repository root
cd frontend
npm.cmd ci
npm.cmd run dev -- --host 127.0.0.1
```

Wait for backend startup *and fixture completion*, then check `/movies` and `/screenings` and the frontend. The Vite proxy expects backend port 8080. Open a fresh private browser window to clear browser-local IDs. For reset, stop both servers with Ctrl+C, close the private window, and start again using a **new** temporary directory and a fresh private window. The dev profile uses `create-drop`; file override and `AUTO_SERVER` permit a second independent H2 connection while running, not durable production storage. Keep the application running during readback. Once stopped and evidence exported, delete only the explicitly identified temporary directory; never delete the normal `backend/data` directory. Do not reset during a connected pilot.

Seed facts from `dev-data.sql` and `DemoFixtures`: users 1, 2, 3; movies Beyond the Silence (110 min, science fiction), The Last Light (115 min, drama), After Hours (120 min, thriller), all 2026 and active. Hall A and B each have 8 rows of 10 active seats, rows 1–6 standard and 7–8 VIP. The first two movies each have three screenings, respectively in Hall A and B, approximately one, two and three days after startup; After Hours has none. IDs are generated: discover and record them; do not assume them across resets. Initially no reservations; all seats are available. Scheduling uses startup time, so record the actual date/time shown and select a screening more than 15 minutes away. Drafts do not hold seats; confirmed and pending approval allocations do. A VIP selection requires approver 3; the default approval window is 60 seconds, capped at screening start, and expiry releases the hold. Cancellation releases an allocation. No reservation edit exists; cancel and rebook for changed plans.

### Independent database readback — private

Use a separate H2 Shell process while the app runs. The exact jar version is available after packaging; if needed locate it under `%USERPROFILE%\.m2\repository\com\h2database\h2`. These commands inspect persisted rows independently of the frontend and API; they do not depend on the browser's claims. `reservation_seats` retains historical links after cancellation, so it alone is **not** an active allocation. Pair status with the availability endpoint and record both. Readbacks can change after pending approval expires; record time and deadline.

```powershell
$c11dir = Get-Content "$env:TEMP/cinema-c11-current.txt"
$c11url = 'jdbc:h2:file:' + ($c11dir -replace '\\','/') + '/cinema;IFEXISTS=TRUE;AUTO_SERVER=TRUE'
$c11h2 = Join-Path $env:USERPROFILE '.m2/repository/com/h2database/h2/2.4.240/h2-2.4.240.jar'
java -cp $c11h2 org.h2.tools.Shell -url $c11url -user sa -sql "SELECT r.id,r.user_id,r.screening_id,r.status,r.cancelled_at,r.approval_deadline,rs.seat_id FROM reservation r LEFT JOIN reservation_seats rs ON r.id=rs.reservation_id ORDER BY r.id,rs.seat_id"
# Replace with the observed screening ID; compare seat IDs with the query above.
Invoke-RestMethod http://localhost:8080/screenings/1/availability | Format-Table seatId,rowNumber,seatNumber,seatType,availability
```

Record the actual screening ID in the URL instead of 1 if different. For setup checks use `Invoke-RestMethod http://localhost:8080/movies` and `/screenings`. Check no reservations with `SELECT COUNT(*) FROM reservation`; inspect `SELECT id FROM cinema_users`, `SELECT seat_type,COUNT(*) FROM seat GROUP BY seat_type`, and actual availability. SQL is evaluator-only. Never expose this section to participants.

## Method A — observed user tasks — NOT RUN

### Validation question
Can a customer independently obtain and later cancel a reservation, and accurately understand the outcome?

### Procedure — private

Run A1 and A2 separately, each after a fresh reset. Begin on the homepage. For A2 create an independent confirmed standard reservation before the participant arrives: discover an upcoming screening ID and an available standard seat ID using the API, then execute the commands below, substituting the IDs. Record the returned ID and give it and the displayed movie/time to the participant; do not run A1 as setup.

```powershell
$body = @{userId=1; screeningId=1; seatIds=@(1)} | ConvertTo-Json
$r = Invoke-RestMethod http://localhost:8080/reservations -Method Post -ContentType 'application/json' -Body $body
Invoke-RestMethod "http://localhost:8080/reservations/$($r.id)/confirm" -Method Post -Headers @{'X-User-Id'='1'}
$r.id
```

Confirm persisted `CONFIRMED` and `UNAVAILABLE` using shared readback before A2. A fresh browser has no remembered ID; the normal reservation lookup accepts the given ID. Do not give navigation instructions. Ask for the participant's belief before readback.

### Participant materials — extract this section only

**Role:** You are a cinema customer. Use the website and the supplied README if useful. Say what you are thinking. You may stop or request help at any time.

**A1:** You want to attend an upcoming screening of Beyond the Silence with one companion. Obtain a reservation for two standard seats for a showing that suits you. Tell us when you believe you are finished and what you believe happened.

**A2:** Your plans have changed and you cannot attend the screening. Manage the existing reservation so you no longer intend to attend. Your reservation ID is: ______. Movie and time: ______. Tell us when you believe you are finished and what you believe happened.

### Criteria and interpretation — private

A1 independent success: participant chooses two standard seats for the stated movie and an upcoming showing, believes the reservation is confirmed, and database shows one corresponding customer 1 `CONFIRMED` reservation with both chosen seats and both unavailable. A draft or a pending request is not a confirmed reservation. A2 independent success: the given reservation is `CANCELLED`, participant understands this, and its seats are available again. Disagreement between belief, UI and database is a finding to investigate, not success. Record partial or assisted completion separately, including errors and time. No statistical generalization from a single participant.

### Evidence and observation form — private

Code/date/environment/SHA: ______ Task: ______ Start/end/elapsed: ______

Starting screening, seat IDs, reservation ID and state: ______

Actions and timestamps: ______ Errors/recovery: ______ Assistance (exact words and effect): ______

Participant statements and belief before readback: ______

Database query/time and rows: ______ Availability/time: ______

Criteria met independently / assisted / incomplete / interrupted (fill in C12): ______ Notes: ______

### Limitations

Two tasks assess isolated goals, not a continuous experience. Demo identity and browser storage do not model real customer accounts; participant observation is not a load, accessibility or security test.

## Method B — structured interview + use — NOT RUN

### Validation question
How do a customer's expectations of reservation status and seat availability compare with what the application actually does?

### Procedure — private

Reset to clean seed, open homepage and ask questions 1–2. Give the practical probe, observe without coaching and ask 3–5 after use. Record expectations before the probe and distinguish statements from evaluator inference. Record reservation/seat IDs, database status and availability using shared readback. Compare each expectation with visible behavior and persisted outcome, noting mismatches and uncertainty; do not infer a preference from silence.

### Participant materials — extract this section only

Role and access are as in Method A. Please think aloud; the README is available.

1. What would you expect to do to arrange seats for a cinema visit?
2. How would you expect to know whether your seats are secured?
3. What did you understand happened to your reservation during that experience?
4. How would you expect the cinema to handle a change in your plans?
5. What, if anything, would you need to understand before relying on this experience?

**Practical probe:** Choose an upcoming Beyond the Silence screening and try to obtain one standard seat for yourself. Explain what you expect before acting and what you believe happened afterwards.

### Criteria and interpretation — private

Before analysis, define a mismatch as a stated expectation or belief contradicted by observed UI or independent persisted state. Record matching, mismatching and unclear statements with supporting evidence. The probe is complete only if the intended standard seat is `CONFIRMED` and unavailable; assistance and misunderstanding are separate observations. Do not convert interview opinions into a binary product acceptance verdict.

### Evidence and observation form — private

Code/date/SHA: ______ Q1–Q5 responses (one per question): ______

Pre-use expectations: ______ Probe actions/errors/help/time: ______ Post-use belief: ______

Reservation and seat IDs: ______ DB rows/time and availability/time: ______

Expectation → observed behavior → persisted state → match/mismatch/unclear: ______

### Limitations

Reported expectations are subjective and may change through use. One interview is exploratory, and the fixture cannot demonstrate real identity or communications.

## Method C — scenario-based acceptance review — NOT RUN

### Validation question
Would the implemented reservation outcomes suit the stakeholder's stated cinema use cases?

### Procedure — private

Present both cards and collect suitability answers and objections before explaining technical criteria. Reset between scenarios. Execute C1 on the running product with the participant; C2 is also executable using a fresh seed and a VIP seat, but assessment alone is permissible. Record UI and independent SQL and availability immediately. For C2 do not imply that pending means approved; if approval is exercised, the evaluator uses the demo approver route as a separate role before the deadline, otherwise record pending or expiry as observed.

### Participant materials — extract this section only

**C1 — standard seats.** You and a friend want to see Beyond the Silence at an upcoming showing. The cinema has seats available. Decide whether this product would support arranging your visit and try to obtain two standard seats.

**C2 — approval.** You want a VIP seat for an upcoming showing of The Last Light. Consider how a request requiring a cinema decision would fit your plans. If invited, try to request that seat.

For each: What outcome would make this suitable for your situation? What concerns or missing information would affect your decision to rely on it? What objections, if any, do you have? Objections: ______

### Criteria and interpretation — private

C1 starts with no reservations and available standard seats. Acceptance evidence requires correct screening and two selected standard seats `CONFIRMED`, unavailable, and a participant who can assess suitability. C2 starts with an available VIP seat and no reservations. Confirming a VIP draft must produce `PENDING_APPROVAL` with deadline and held seat; approval by fixture 3 before deadline yields `CONFIRMED`, while expiry or rejection releases it. Capture timely state and compare to stakeholder expectations. The participant's suitability judgment and technical criteria are separate; an objection is not overridden by a successful database check. Proxy feedback is not formal customer acceptance.

### Evidence and observation form — private

Scenario/code/date: ______ Initial movie/screening/seat and state: ______

Expected suitability / objections: ______ Actions/help/time: ______ Participant belief: ______

SQL rows/deadline/time: ______ Availability/time: ______ Criteria and objections assessment: ______

### Limitations

Scenarios simplify real cinema operations and use a proxy. The 60-second VIP deadline limits discussion during execution; expiration is a valid observation, not an approval.

## Method D — short realistic pilot — NOT RUN

### Validation question
Can an unfamiliar customer complete a reservation lifecycle and understand the consequences when their plans change?

### Procedure — private

Recommended C12 method: allow 15–30 minutes including consent, use and debrief. Reset once, start at homepage, give the first story paragraph, then deliver the change only after the participant signals completion or stops. Do not reset between stages. Ask for belief at each stage and record reservation IDs. Read database state after each stage without showing it to the participant; verify old and new seats and status. If stage one is incomplete, record it and let the participant proceed as far as possible without creating a reservation for them. Do not supply a solution.

### Participant materials — extract this section only

**Role:** You are arranging a cinema visit for yourself and a friend. The website and its README are available. Think aloud; you can request help or stop.

**Story:** You plan to see Beyond the Silence at an upcoming showing. Arrange two standard seats for a time that suits you. Tell us when you believe you have finished and what happened.

**Change, presented later:** Your friend can no longer attend, but you would still like to see the same movie on your own. Use the product to deal with the original plans and arrange your own visit. Tell us when you believe you have finished and what happened.

**Debrief:** What did you believe happened at each stage? What information helped or confused you? How would you expect this to work in a real cinema? What would you need before relying on it?

### Criteria and interpretation — private

Predeclare: first stage requires one customer 1 `CONFIRMED` reservation for two standard seats and both unavailable; second stage requires that original reservation `CANCELLED`, a new `CONFIRMED` reservation for one standard seat at an upcoming Beyond the Silence screening, and the original seats available except any reused by the new reservation. Check seat identity per screening. Capture participant understanding, help, delays and incorrect beliefs separately. Full independent success requires both stages and correct beliefs without assistance; assisted or partial progress is recorded separately. A failure to rebook may expose a usability issue but does not by itself establish the cause. No prefilled findings or verdict.

### Evidence and observation form — private

Code/date/SHA/environment: ______ Consent recorded separately: ______

Stage | Start/end | Actions, errors, participant statements | Help and effect | Belief | Reservation/screening/seat IDs

Initial | ______ | ______ | ______ | ______ | ______

Change | ______ | ______ | ______ | ______ | ______

DB rows and availability after stage one, with time: ______

DB rows and availability after stage two, with time: ______

Debrief responses: ______ Criteria independently/assisted/partial/interrupted: ______ Findings/verdict (C12 only): ______

### Limitations

This is a simulated story with demo identities and seeded screenings, no real purchase or other customer pressure. One external participant gives directional evidence, not population representativeness or formal acceptance. Rebooking may reuse an original seat; verify final allocation per screening rather than assuming every old seat is available.

## C12 evaluator checklist — private

Method D is selected for C12 because the same customer must find a screening, secure two seats, interpret confirmation, respond to a change, release the original allocation and secure a new one. The continuous story tests the core lifecycle and the customer's understanding across both outcomes; it does not test the VIP approval flow. Give the participant only the separate [scenario card](C12_PARTICIPANT_SCENARIO.md), one stage at a time.

Use the shared setup and readback above. Before the session record the actual commit, working-tree changes, OS, browser and time zone; confirm fixture completion and the empty reservation table. Allow 15–30 minutes. Record eligibility and relevant experience without a name. Obtain voluntary agreement to anonymous notes and timings; store any identifying consent separately. Do not record audio or video without separate agreement. Begin at the homepage in a fresh private window, with the README available. Start the timer, give the first paragraph, and observe without navigation instructions. Ask for the participant's belief before the independent SQL and availability readback. Only then present the change; keep the same database and browser. If the first stage is incomplete, do not create its reservation for the participant. Repeat observation, belief and readback, then debrief. Follow the shared assistance policy and record interruptions and assistance verbatim. Evaluate against the predeclared Method D criteria above, distinguishing independent, assisted, partial and interrupted outcomes. Preserve uncertainty and conflicting evidence.

### C12 session record — private, blank until execution

Anonymous ID: ______  Date/time/time zone: ______  Revision and working-tree changes: ______

Environment/browser: ______  Eligibility, relationship and relevant experience: ______

Voluntary agreement to anonymous notes and timings obtained (consent stored separately): ______  Separate recording agreement, if applicable: ______

| Stage | Start / end / elapsed | Actions, errors, statements and timestamps | Assistance: time, exact words, reason and effect | Belief before readback | Reservation, screening and seat IDs |
| --- | --- | --- | --- | --- | --- |
| Initial | | | | | |
| Change | | | | | |

Independent SQL query, timestamp and rows after initial stage: ______  Availability and timestamp: ______

Independent SQL query, timestamp and rows after change: ______  Availability for each relevant screening and timestamp: ______

Debrief responses (each question on scenario card): ______

Criteria and evidence; independent / assisted / partial / interrupted: ______

Findings, supporting evidence and uncertainty: ______  Decision and rationale: ______

Session-specific limitations and interruptions: ______

- [ ] Record revision, working tree, environment, anonymous code and eligibility; obtain agreement.
- [ ] Run shared setup, check fresh seed, open private browser and provide normal README.
- [ ] Print only Method D participant material; keep this checklist, criteria, SQL and forms private.
- [ ] Explain voluntary participation and think-aloud; start timer; observe first stage without coaching.
- [ ] Record belief, IDs, persisted state and availability; present changed circumstances.
- [ ] Observe second stage and debrief; record assistance exactly and stop time.
- [ ] Independently query both reservations and relevant screening availability; complete blank form and distinguish evidence from interpretation.
- [ ] Stop both servers, close private browser, preserve agreed anonymous notes and remove the identified temporary database directory.
