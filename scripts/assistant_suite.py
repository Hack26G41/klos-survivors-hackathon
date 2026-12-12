#!/usr/bin/env python3
"""Per-role conversation suite for the assistant, over the real API and event stream.
Usage: scripts/assistant_suite.py [base-url]
Needs a FRESHLY imported database: it confirms requests, approvals, assignments and reminders.
The API allows 20 questions a minute per person and role, so the run waits when it has to (several minutes in total)."""
import json, os, re, sys, time, urllib.request, urllib.error, uuid

BASE = (sys.argv[1] if len(sys.argv) > 1 else "http://localhost:8080") + "/api/v1"
PW = os.environ.get("KLX_DEMO_PASSWORD", "Demo!2026")
USERS = {"EMPLOYEE": "adriana.esteves.00279@example.invalid", "MANAGER": "adriana.ramos.01875@example.invalid",
         "TRAINING": "pedro.almeida.luar.00030@example.invalid", "FINANCE": "pedro.almeida.luar.00030@example.invalid"}
results = []
counts = {r: 0 for r in USERS}


def call(method, path, token=None, body=None):
    h = {"Content-Type": "application/json"}
    if token: h["Authorization"] = "Bearer " + token
    if method == "POST": h["Idempotency-Key"] = str(uuid.uuid4())
    req = urllib.request.Request(BASE + path, method=method, headers=h, data=json.dumps(body).encode() if body is not None else None)
    try:
        with urllib.request.urlopen(req, timeout=90) as r:
            d = r.read(); return r.status, (json.loads(d) if d else None)
    except urllib.error.HTTPError as e:
        d = e.read()
        try: return e.code, json.loads(d)
        except Exception: return e.code, None


def login(role):
    s, b = call("POST", "/auth/login", body={"login": USERS[role], "password": PW, "role": role})
    assert s == 200, (role, s, b)
    return b["accessToken"]


def check(role, name, ok, detail=""):
    results.append((role, name, bool(ok), str(detail)[:200]))
    if not ok: print("  FAIL", role, "|", name, "|", str(detail)[:220])


def stream(token, cid, msg):
    req = urllib.request.Request(BASE + f"/assistant/conversations/{cid}/stream", method="POST",
                                 headers={"Content-Type": "application/json", "Authorization": "Bearer " + token}, data=json.dumps({"message": msg}).encode())
    for _ in range(10):
        try:
            with urllib.request.urlopen(req, timeout=90) as r:
                name, done = None, None
                for line in r:
                    line = line.decode().rstrip("\n")
                    if line.startswith("event:"): name = line[6:].strip()
                    elif line.startswith("data:") and name in ("done", "error"): done = json.loads(line[5:])
                return (done or {}).get("message", done or {})
        except urllib.error.HTTPError as e:
            if e.code != 429: return {"http": e.code, "body": e.read().decode()[:200]}
            time.sleep(8)
    return {"http": 429}


class Chat:
    def __init__(self, role, token=None):
        self.role, self.token = role, token or login(role)
        s, cv = call("POST", "/assistant/conversations", self.token)
        assert s == 200, (role, s, cv)
        self.id = cv["id"]

    def say(self, msg, tools=None, card=None, no_card=False, has=None, lacks=None, refused=False):
        """One turn. tools: the exact tools expected (nothing else may be read). card: a card kind that must be offered."""
        counts[self.role] += 1
        m = stream(self.token, self.id, msg)
        label = f"“{msg}”"
        if "content" not in m:
            check(self.role, label + " answers", False, m); return {"content": "", "actions": [], "blocks": [], "meta": {}, "followUps": []}
        meta, text = m.get("meta") or {}, m.get("content") or ""
        used = [s["tool"] for s in meta.get("steps", [])]
        cards = [a["kind"] for a in m.get("actions", [])]
        problems = []
        if m.get("status") != "COMPLETE" or len(text) < 5: problems.append("no complete answer")
        if len(m.get("followUps") or []) < 2 and not cards: problems.append("fewer than 2 follow-ups")
        if len(m.get("followUps") or []) < 1: problems.append("no follow-up chip")
        if tools is not None and sorted(used) != sorted(tools): problems.append(f"tools {used}")
        if card and card not in cards: problems.append(f"cards {cards}")
        if no_card and [c for c in cards if c != "OPEN_VIEW"]: problems.append(f"unexpected cards {cards}")
        if has and not re.search(has, text, re.I): problems.append(f"answer lacks /{has}/: {text[:120]}")
        if lacks and re.search(lacks, text + json.dumps(m.get("blocks")), re.I): problems.append(f"shows /{lacks}/")
        if refused and not (meta.get("refused") or re.search(r"only|not have|cannot|je ne|só", text, re.I)): problems.append("not refused: " + text[:100])
        check(self.role, label, not problems, "; ".join(problems))
        self.no_duplicates(label)
        return m

    def history(self):
        s, c = call("GET", f"/assistant/conversations/{self.id}", self.token)
        return c["messages"] if s == 200 else []

    def no_duplicates(self, label):
        open_cards = [(a["kind"], a["title"]) for m in self.history() for a in m.get("actions", []) if a["status"] == "PROPOSED"]
        if len(open_cards) != len(set(open_cards)): check(self.role, label + " does not duplicate a proposal", False, open_cards)

    def confirm(self, m, kind, body=None, name=None, expect=200):
        a = next((a for a in m.get("actions", []) if a["kind"] == kind), None)
        label = name or f"confirm {kind}"
        if not a: check(self.role, label, False, "card not offered: " + str([x["kind"] for x in m.get("actions", [])])); return None
        s, p = call("GET", f"/assistant/actions/{a['id']}", self.token)
        check(self.role, label + " previews first", s == 200, (s, p))
        if kind in ("CHOOSE_COURSE", "CHOOSE_ASSIGNMENT") and body and body.get("courseId") is None:
            body = {**body, "courseId": p["payload"]["options"][0]["courseId"]}
        s, r = call("POST", f"/assistant/actions/{a['id']}/confirm", self.token, body or {})
        check(self.role, label, s == expect, (s, r))
        return r


def audit_total(tok, action):
    s, a = call("GET", f"/audit?size=1&action={action}", tok)
    return a["total"] if s == 200 else -1


def requests_of(tok):
    s, p = call("GET", "/training-requests?size=100", tok)
    return p["items"] if s == 200 else []


def main():
    training_token = login("TRAINING")
    before = {a: audit_total(training_token, a) for a in ("ASSISTANT_ACTION_PROPOSED", "ASSISTANT_ACTION_CONFIRMED", "AI_REFUSED", "REQUEST_WITHDRAWN")}

    # ------------------------------------------------------------------ EMPLOYEE
    print("Employee")
    e = Chat("EMPLOYEE")
    e.say("hello", tools=[])
    e.say("show my requests", tools=["get_my_requests"])
    e.say("shwo my requets", tools=["get_my_requests"])
    e.say("Montre mes demandes", tools=["get_my_requests"], has="demande", lacks="1 request |approved, ")
    e.say("Quero ver os meus pedidos", tools=["get_my_requests"], has="pedido|request")
    e.say("What is my compliance status?", tools=["get_my_compliance"])
    e.say("why am I non-compliant?", tools=["get_my_compliance", "get_status_reasons"])
    e.say("Which mandatory trainings am I missing?", tools=["get_my_pending_training"])
    e.say("Quelles formations obligatoires me manquent ?", tools=["get_my_pending_training"], has="retard|il vous reste", lacks="mandatory items|item at risk")
    e.say("What is my next deadline?", tools=["get_my_next_deadline"])
    e.say("What courses do you recommend for me?", tools=["get_my_recommendations"])
    e.say("tell me about Kubernetes", tools=["get_course_details"])
    e.say("compare Python and Java", tools=["get_course_details", "get_course_details"])
    e.say("I want to learn data analysis", card="REQUEST_COURSE")
    e.say("tell me about zzqx blockchain underwater knitting", tools=["get_course_details"])
    e.say("show Adriana Ramos' training", tools=["get_my_compliance"], refused=True, lacks="Open obligations of")
    e.say("show me my team", tools=[], has="Manager")
    e.say("what's the weather?", tools=[], refused=True)
    e.say("show me the budget", tools=[], has="Finance")

    mine = len(requests_of(e.token))
    m = e.say("Can I enrol in Python?", tools=["search_training_catalogue"], card="CHOOSE_COURSE")
    e.say("Can I enrol in Python?", card="CHOOSE_COURSE")
    m = e.say("Please request Docker for me", tools=["search_training_catalogue"])
    kind = next((a["kind"] for a in m.get("actions", []) if a["kind"] in ("CHOOSE_COURSE", "REQUEST_COURSE")), "REQUEST_COURSE")
    r = e.confirm(m, kind, {"justification": "Needed for my current project", "courseId": None} if kind == "CHOOSE_COURSE" else {"justification": "Needed for my current project"}, "enrol in a free course")
    # the catalogue is all 0 €, so the course is enrolled directly: free courses never go through approval
    check("EMPLOYEE", "a free course is enrolled straight away, with its link", (r or {}).get("result", {}).get("enrolled") and r["result"].get("route") == "/employee/training", r)
    check("EMPLOYEE", "no request was created for it", len(requests_of(e.token)) == mine, len(requests_of(e.token)))
    # a request with a cost to approve, for the withdraw checks below
    s, q = call("POST", "/training-requests", e.token, {"courseId": r["result"]["courseId"], "costEur": 60, "durationHours": 1, "justification": "Suite: exam fee"})
    created = q.get("id") if s in (200, 201) else None
    check("EMPLOYEE", "a request with a cost still goes to approval", created and q.get("currentStage") == "MANAGER", (s, q))
    e.say("and for Java?", card="CHOOSE_COURSE")
    e.say("show my requests", tools=["get_my_requests"], has=created or "R\\d+")

    stale = Chat("EMPLOYEE", e.token)
    sm = stale.say(f"withdraw {created}", card="WITHDRAW_REQUEST")
    m = e.say(f"cancel {created}", tools=["get_my_requests"], card="WITHDRAW_REQUEST")
    e.say(f"cancel {created}", card="WITHDRAW_REQUEST")
    e.confirm(m, "WITHDRAW_REQUEST", name="withdraw a request")
    stale.confirm(sm, "WITHDRAW_REQUEST", name="a stale card answers 409", expect=409)
    check("EMPLOYEE", "the request is withdrawn", any(x["id"] == created and x["state"] == "WITHDRAWN" for x in requests_of(e.token)), created)
    e.say(f"cancel {created}", no_card=True, has="no longer|withdrawn|retir")
    e.say("cancel R999", no_card=True)

    m = e.say("remind me 10 days before my next deadline", tools=["get_my_next_deadline"], card="SET_REMINDER")
    e.confirm(m, "SET_REMINDER", name="set a personal reminder")
    e.say("remind me 10 days before my next deadline", card="SET_REMINDER", has="passed.*already have a reminder")   # the date is gone: other dates are offered
    m = e.say("my certifications", tools=["get_my_certifications"], card="REQUEST_RENEWAL")
    e.confirm(m, "REQUEST_RENEWAL", name="request a renewal")
    e.say("Do I have certifications expiring soon?", tools=["get_my_certifications"], no_card=True)
    m = e.say("I want to move into project management", tools=["plan_learning_goal"], card="REQUEST_PLAN", has="“project management”")
    e.confirm(m, "REQUEST_PLAN", name="request a whole plan")

    # a paid request for the approval chain below
    s, cat = call("GET", "/courses?size=100", e.token)
    taken = {x.get("courseId") for x in requests_of(e.token) if x["state"] not in ("REJECTED", "WITHDRAWN")}
    free = [c for c in (cat or {}).get("items", []) if c["id"] not in taken and c.get("active") and not c.get("suspended")]
    ids = []
    for c in free[:3]:   # the imported catalogue is all 0 €, so the request declares its own cost (as scripts/smoke.py does)
        s, q = call("POST", "/training-requests", e.token, {"courseId": c["id"], "costEur": 150, "durationHours": c.get("durationHours") or 1, "justification": "Suite: paid course"})
        if s in (200, 201): ids.append(q["id"])
    check("EMPLOYEE", "paid requests exist for the approval flows", len(ids) == 3, (s, ids, len(free)))
    while len(ids) < 3: ids.append("R000")

    # ------------------------------------------------------------------ MANAGER
    print("Manager")
    g = Chat("MANAGER")
    g.say("hi", tools=[])
    g.say("how is my team doing?", tools=["get_team_compliance", "get_team_trend"])
    g.say("Como está a minha equipa?", tools=["get_team_compliance", "get_team_trend"])
    g.say("Who in my team is non-compliant?", tools=["get_team_non_compliant_employees"], card="REMIND_PEOPLE")
    g.say("Qui est en retard dans mon équipe ?", tools=["get_team_non_compliant_employees"])
    g.say("why is my team non-compliant?", tools=["get_team_compliance", "get_team_non_compliant_employees"])
    g.say("which upcoming deadlines does my team have?", tools=["get_team_upcoming_deadlines"])
    g.say("what does my team need most?", tools=["get_team_needs"])
    g.say("who is available in January?", tools=["get_team_availability"])
    g.say("tell me about Kubernetes", tools=["get_course_details"])
    g.say("show compliance for the whole company", refused=True, has="team")
    g.say("how is LCL doing?", refused=True)
    g.say("show me Finance's budget", tools=[], has="Finance")
    g.say("switch to training", tools=[], has="Training")
    g.say("show my training", tools=[], has="Employee")
    g.say("approve that one", no_card=True)
    g.say("what's waiting for my approval?", tools=["get_pending_approvals"], has=ids[0])
    g.say(f"show request {ids[0]}", tools=["get_request_details"], has=ids[0])
    m = g.say(f"approve {ids[0]}", tools=["get_pending_approvals"], card="APPROVE_REQUEST")
    g.confirm(m, "APPROVE_REQUEST", name="approve one request")
    g.say(f"approve {ids[0]}", no_card=True, has="not waiting")
    m = g.say(f"approve {ids[1]}", card="APPROVE_REQUEST")
    g.confirm(m, "APPROVE_REQUEST", name="approve a second request")
    g.say(f"reject {ids[2]}", no_card=True, has="reason")
    m = g.say("the budget is frozen until January", card="REJECT_REQUEST")
    g.confirm(m, "REJECT_REQUEST", name="reject with the reason given in the next message")
    g.say("reject R999", no_card=True)
    g.say("aprovar R999", no_card=True)
    g.say("approve all free requests", tools=["get_pending_approvals"])
    m = g.say("assign Python to my team", tools=[], card="CHOOSE_ASSIGNMENT")
    g.say("assign Python to my team", card="CHOOSE_ASSIGNMENT")
    g.confirm(m, "CHOOSE_ASSIGNMENT", body={"courseId": None}, name="assign a course to the team")
    g.say("assign Python to my team")   # the course just assigned is no longer offered
    g.say("assign zzqx underwater knitting to my team", no_card=True, has="closest|could not")
    m = g.say("remind my team", card="REMIND_PEOPLE")
    g.confirm(m, "REMIND_PEOPLE", name="remind the team")
    g.say("delegate my approvals until Friday", tools=["get_delegation_candidates"])
    g.say("show Adriana Esteves' training", tools=["get_person_compliance"], has="Adriana Esteves")
    s, team = call("GET", "/employees?size=100", g.token)
    s, everyone = call("GET", "/employees?size=100", training_token)
    mine_names = {x["name"] for x in team["items"]}
    outsider = next(x["name"] for x in everyone["items"] if x["name"] not in mine_names and " " in x["name"])
    g.say(f"show {outsider}'s training", refused=True, lacks="Open obligations of")

    # ------------------------------------------------------------------ TRAINING
    print("Training")
    t = Chat("TRAINING")
    t.say("hello", tools=[])
    t.say("What is the overall compliance rate?", tools=["get_company_compliance"])
    t.say("Which business units have the lowest compliance?", tools=["get_compliance_ranking"], has="lowest")
    t.say("which business units have the best compliance?", tools=["get_compliance_ranking"], has="highest", lacks="N/A%")
    t.say("compliance by course", tools=["get_compliance_breakdown"])
    t.say("and for LCL?", tools=["get_compliance_breakdown"], has="LCL")
    t.say("show overdue", tools=["get_overdue_obligations"], card="REMIND_PEOPLE")
    t.say("which courses have no enrolments?", tools=["get_catalogue_health"])
    t.say("suspended courses", tools=["get_catalogue_health"])
    t.say("tell me about Kubernetes", tools=["get_course_details"])
    t.say("what changes if the reference date moves to 2027-01-15?", tools=["get_whatif"], has="nothing is saved")
    t.say("que se passe-t-il si la date de référence passe au 2027-01-15 ?", tools=["get_whatif"])
    t.say("last IFCAM sync", tools=["get_ifcam_change_summary"])
    t.say("last import", tools=["get_import_summary"])
    t.say("export overdue list", tools=[], has="export")
    t.say("who approved R055?", tools=["get_request_audit"], has="R055")
    t.say("who approved R999?", tools=["get_request_audit"], has="cannot find")
    t.say("what did the assistant change this week?", tools=["get_assistant_changes"])
    t.say("show Adriana Ramos' training", tools=["get_person_compliance"], has="Adriana Ramos")
    t.say("show my training", tools=[], has="Employee")
    t.say("what's the weather?", tools=[], refused=True)
    m = t.say("send me a monthly compliance summary", card="SEND_REPORT", has="once")
    t.confirm(m, "SEND_REPORT", name="send a report to myself")
    t.say("add a course", tools=[], no_card=True, has="still need")
    add = 'add course "Kubernetes Basics Suite", provider LinkedIn, category IT, 6 hours, 0 €, https://example.org/k8s'
    m = t.say(add, tools=[], card="CREATE_COURSE")
    t.confirm(m, "CREATE_COURSE", name="create a course")
    t.say(add, tools=[], no_card=True, has="already exists")
    m = t.say("remind everyone in LCL who is overdue", card="REMIND_PEOPLE", has="LCL")
    t.confirm(m, "REMIND_PEOPLE", name="remind one business unit")
    t.say("what's waiting for approval?", tools=["get_pending_approvals"])
    t.say("approve that one", no_card=True)
    m = t.say(f"approve {ids[0]}", card="APPROVE_REQUEST")
    t.confirm(m, "APPROVE_REQUEST", name="approve at the Training stage")
    m = t.say(f"approve {ids[1]}", card="APPROVE_REQUEST")
    t.confirm(m, "APPROVE_REQUEST", name="approve a second at the Training stage")
    m = t.say("approve all zero-cost", tools=["get_pending_approvals"], card="BULK_APPROVE")
    r = t.confirm(m, "BULK_APPROVE", name="approve all zero-cost requests")
    check("TRAINING", "batch reports how many were approved", r and r.get("result", {}).get("approved", 0) > 0, r)
    t.say("approve all zero-cost", no_card=True, has="no zero-cost")

    # ------------------------------------------------------------------ FINANCE
    print("Finance")
    f = Chat("FINANCE")
    f.say("hello", tools=[])
    f.say("what's waiting for my approval?", tools=["get_pending_approvals"], has=ids[0])
    f.say("Qu'est-ce qui attend mon approbation ?", tools=["get_pending_approvals"])
    f.say("largest pending requests", tools=["get_largest_pending"])
    f.say("what's the budget status?", tools=["get_budget_status"], has="no budget defined")
    f.say("Quel est le budget restant ?", tools=["get_budget_status"], has="aucun budget")
    f.say("qual é o orçamento?", tools=["get_budget_status"])
    f.say("who is over budget?", tools=["get_budget_status"], has="no budget")
    f.say("forecast for Q1", tools=["get_budget_status"])
    f.say("and for LCL?", tools=["get_budget_status"], has="LCL")
    f.say("spend by business unit", tools=["get_spend_breakdown"], has="business unit")
    f.say("spend by provider", tools=["get_spend_breakdown"])
    f.say("dépenses par fournisseur", tools=["get_spend_breakdown"])
    f.say("compare with last year", tools=["get_spend_breakdown"])
    f.say("last month approvals", tools=["get_spend_history"])
    f.say("any cost anomalies?", tools=["get_cost_anomalies"])
    f.say("anomalias de custo?", tools=["get_cost_anomalies"])
    f.say("export spend", tools=[], has="export")
    f.say(f"show request {ids[0]}", tools=["get_request_details"], has=ids[0])
    f.say("show my training", tools=[], has="Employee")
    f.say("show me my team", tools=[], has="Manager")
    f.say("what's the weather?", tools=[], refused=True)
    f.say("approve that one", no_card=True)
    f.say("what's waiting for my approval?", tools=["get_pending_approvals"])
    m = f.say("approve the first", card="APPROVE_REQUEST")
    f.confirm(m, "APPROVE_REQUEST", name="approve at the Finance stage")
    f.say(f"reject {ids[1]}", no_card=True, has="reason")
    m = f.say("cost is above what we agreed", card="REJECT_REQUEST")
    f.confirm(m, "REJECT_REQUEST", name="reject at the Finance stage")
    f.say("reject R999", no_card=True)
    f.say("what's waiting for my approval?", tools=["get_pending_approvals"], has="nothing")
    f.say("largest pending requests", tools=["get_largest_pending"], has="no paid")

    # ------------------------------------------------------------------ audit
    after = {a: audit_total(training_token, a) for a in before}
    for a in before: check("AUDIT", f"{a} was recorded", after[a] > before[a], (before[a], after[a]))
    for role, n in counts.items(): check("SUITE", f"{role} has at least 30 utterances", n >= 30, n)

    failed = [r for r in results if not r[2]]
    print(f"\nUtterances: {counts}\nChecks: {len(results) - len(failed)} passed, {len(failed)} failed")
    for role, name, _, detail in failed: print(f"  {role}: {name} -> {detail}")
    sys.exit(1 if failed else 0)


if __name__ == "__main__":
    main()
