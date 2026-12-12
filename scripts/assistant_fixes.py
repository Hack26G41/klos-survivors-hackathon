#!/usr/bin/env python3
"""One end-to-end check for each assistant problem fixed in phase 1, and for the improvements after them. Needs the app running on a FRESH database."""
import json, os, sys, urllib.error, urllib.request

BASE = os.environ.get("KLX_BASE", "http://localhost:8080/api/v1")
PASSWORD = os.environ.get("KLX_DEMO_PASSWORD", "Demo!2026")
USERS = {"EMPLOYEE": "adriana.esteves.00279@example.invalid", "MANAGER": "adriana.ramos.01875@example.invalid",
         "TRAINING": "pedro.almeida.luar.00030@example.invalid", "FINANCE": "pedro.almeida.luar.00030@example.invalid"}
failures, passed = [], 0


def call(method, path, token=None, body=None):
    headers = {"Content-Type": "application/json", **({"Authorization": "Bearer " + token} if token else {})}
    req = urllib.request.Request(BASE + path, method=method, headers=headers, data=None if body is None else json.dumps(body).encode())
    try:
        with urllib.request.urlopen(req, timeout=60) as r:
            return r.status, json.loads(r.read() or b"null")
    except urllib.error.HTTPError as e:
        return e.code, json.loads(e.read() or b"null")


class Chat:
    def __init__(self, role):
        self.token = call("POST", "/auth/login", body={"login": USERS[role], "password": PASSWORD, "role": role})[1]["accessToken"]
        self.id = call("POST", "/assistant/conversations", self.token)[1]["id"]

    def ask(self, text):
        req = urllib.request.Request(f"{BASE}/assistant/conversations/{self.id}/stream", method="POST", data=json.dumps({"message": text}).encode(),
                                     headers={"Content-Type": "application/json", "Authorization": "Bearer " + self.token})
        event, out = None, {}
        with urllib.request.urlopen(req, timeout=60) as r:
            for line in r:
                line = line.decode().rstrip("\n")
                if line.startswith("event:"):
                    event = line[6:].strip()
                elif line.startswith("data:") and event in ("done", "error"):
                    out = json.loads(line[5:])
        m = out.get("message", out)
        return {"content": m.get("content") or "", "blocks": m.get("blocks") or [], "actions": m.get("actions") or [],
                "tools": [s.get("tool") for s in (m.get("meta") or {}).get("steps", [])], "error": out.get("error") or ("" if m.get("content") else str(out))}

    def action(self, action_id, confirm=None):
        if confirm is None:
            return call("GET", f"/assistant/actions/{action_id}", self.token)[1]
        return call("POST", f"/assistant/actions/{action_id}/confirm", self.token, confirm)


def check(number, name, ok, detail=""):
    global passed
    if ok:
        passed += 1
    else:
        failures.append(f"#{number} {name}: {str(detail)[:400]}")


def cards(answer, kind):
    return [a for a in answer["actions"] if a["kind"] == kind]


# 2 compliance uses the dashboard totals
e = Chat("EMPLOYEE")
a = e.ask("What is my compliance status?")
tiles = {t["label"]: t["value"] for b in a["blocks"] if b["type"] == "stats" for t in b["tiles"]}
check(2, "dashboard totals in the answer", all(w in a["content"] for w in ("compliant", "at risk", "non-compliant")) and "completed" not in a["content"], a["content"])
check(2, "dashboard totals in the tiles", {"Compliant", "At risk", "Non-compliant"} <= tiles.keys(), tiles)
# 3 no learning path
a = e.ask("How far am I in my learning path?")
check(3, "says no path is assigned", "no learning path assigned" in a["content"], a["content"])
# 4 a reminder date in the past is said, not replaced silently
a = e.ask("Remind me 10 days before my next deadline")
reminders = cards(a, "SET_REMINDER")
check(4, "says the date has passed and offers alternatives", "has passed" in a["content"] and len(reminders) >= 2, (a["content"], a["actions"]))
e.action(reminders[0]["id"], {})
a = e.ask("Remind me 1 day before my next deadline")
check(4, "a new number of days moves the existing reminder", len(cards(a, "SET_REMINDER")) == 1, (a["content"], a["actions"]))
# 6 the courses that were found are compared
a = e.ask("Compare Python and Java")
check(6, "both courses are compared", "Python" in a["content"] and "Java" in a["content"] and "no Python" not in a["content"] and any(b.get("title") == "Course comparison" for b in a["blocks"]), a["content"])

# 5 French and Portuguese, answer and table
m = Chat("MANAGER")
for question, words, title in (("Qui est en retard dans mon équipe ?", ("collaborateurs", "non conformes"), "Personnes non conformes"),
                               ("Quem está em atraso na minha equipa?", ("subordinados", "não conformes"), "Pessoas não conformes")):
    a = m.ask(question)
    table = next((b for b in a["blocks"] if b["type"] == "table"), {})
    check(5, "answer and table in the question's language: " + question, all(w in a["content"] for w in words) and table.get("title") == title
          and not {"Name", "Status", "Overdue"} & {c["label"] for c in table.get("columns", [])}, (a["content"][:200], table.get("title"), table.get("columns")))
# 8 several courses match: the person chooses
a = m.ask("assign Python to my team")
chooser = cards(a, "CHOOSE_ASSIGNMENT")
check(8, "shows the course chooser", bool(chooser) and not cards(a, "ASSIGN_COURSE"), (a["content"], a["error"], a["actions"]))
if chooser:
    options = m.action(chooser[0]["id"])["payload"]["options"]
    status, result = m.action(chooser[0]["id"], {"courseId": options[0]["courseId"]})
    check(8, "confirming the chosen course assigns it", status == 200 and result["status"] == "CONFIRMED", (status, result))
# 9 people just reminded are not offered again
r = Chat("MANAGER")
a = r.ask("remind my team")
offer = cards(a, "REMIND_PEOPLE")
check(9, "first time offers the reminder", bool(offer), a["actions"])
status, result = r.action(offer[0]["id"], {})
a = r.ask("remind my team")
check(9, "says they were just reminded", status == 200 and not cards(a, "REMIND_PEOPLE") and "reminded" in a["content"], (status, a["content"][:300], a["actions"]))

# 10 the unit's overall rate comes first
t = Chat("TRAINING")
t.ask("Which business units have the lowest compliance?")
a = t.ask("And for LCL?")
check(10, "overall rate first", a["content"].startswith("LCL overall") and "rank" in a["content"], a["content"])
# 11 no synchronization yet
a = t.ask("Last IFCAM sync")
check(11, "says none has been run", "No IFCAM synchronization has run yet" in a["content"], a["content"])

# 7 no budget is not a negative balance
f = Chat("FINANCE")
rows = call("GET", "/finance/budget", f.token)[1]["rows"]
check(7, "page data has no remaining without a budget", all(x["remaining"] is None for x in rows if float(x["budget"] or 0) == 0), rows[:3])
for question, words in (("what's the budget status?", "No budget"), ("forecast for Q1", "whole year"), ("Quel est l'état du budget ?", "budget")):
    a = f.ask(question)
    check(7, "no negative remaining: " + question, words in a["content"] and "-6,000" not in json.dumps(a) and "-6000" not in json.dumps(a), a["content"])
# 12 a colleague's training is refused plainly
for question, words in (("show Adriana Ramos' training", "can't show"), ("Show me Adriana's training", "can't show"), ("What training has my colleague done?", "can't show"), ("Is Joao compliant?", "can't show"), ("Montre-moi la formation d'Adriana Ramos", "ne peux pas")):
    a = f.ask(question)
    check(12, "plain refusal: " + question, words in a["content"] and "Here is yours" not in a["content"] and not a["tools"], (a["content"], a["tools"]))

# ---- improvements
# a follow-ups point at the last answer
q = Chat("TRAINING")
q.ask("pending approvals")
a = q.ask("approve the second one")
check("a", "approves the second listed request", len(cards(a, "APPROVE_REQUEST")) == 1, (a["content"], a["actions"]))
a = q.ask("and the first one?")
check("a", "the same for the first", len(cards(a, "APPROVE_REQUEST")) == 1, (a["content"], a["actions"]))
# b one card decides several requests; rejection needs a reason
b = Chat("TRAINING")
a = b.ask("pending approvals")
card = cards(a, "BULK_DECIDE")
check("b", "offers a decision card", bool(card), a["actions"])
if card:
    rows = b.action(card[0]["id"])["rows"]
    pick = [r["id"] for r in rows[-2:]]
    status, _ = b.action(card[0]["id"], {"decision": "REJECTED", "requestIds": pick})
    check("b", "no rejection without a reason", status == 422, status)
    status, result = b.action(card[0]["id"], {"decision": "REJECTED", "requestIds": pick, "justification": "Not in this year's plan"})
    check("b", "rejects the selected ones", status == 200 and result["result"].get("rejected") == len(pick), (status, result))
# c my week, for every role
for role in USERS:
    a = Chat(role).ask("My week")
    check("c", "briefing for " + role, len(a["tools"]) >= 2 and not a["error"], (a["content"], a["error"]))
a = Chat("MANAGER").ask("Ma semaine")
check("c", "briefing in French", "collaborateur" in a["content"] or "équipe" in a["content"], a["content"])
# d why: rule, date and record
w = Chat("EMPLOYEE")
w.ask("What is my compliance status?")
for question in ("Why?", "Why am I non-compliant?"):
    a = w.ask(question)
    table = next((x for x in a["blocks"] if x.get("title") == "Why this status"), {})
    keys = {c["key"] for c in table.get("columns", [])}
    check("d", question, {"rule", "deadline", "record"} <= keys and table.get("rows"), (a["content"], a["blocks"]))

# e only questions the app can answer are suggested
h = Chat("EMPLOYEE")
starters = [q for group in call("GET", "/assistant/capabilities", h.token)[1]["starters"].values() for q in group]
check("e", "no learning-path question without a path", starters and not any("learning path" in q.lower() for q in starters), starters)
for q_ in starters:
    a = h.ask(q_)
    check("e", "starter is answered: " + q_, a["tools"] and not a["error"], (a["content"], a["error"]))
# f, g a long list is a short sentence; the table carries the rows
a = Chat("MANAGER").ask("Who in my team is non-compliant?")
table = next(x for x in a["blocks"] if x["type"] == "table")
check("g", "names are not listed in the sentence", "see the list below" in a["content"] and len(a["content"]) < 250, a["content"])
check("f", "the table has the rows and the real total", table["total"] == 53 and len(table["rows"]) == 50 and table["link"]["route"].endswith("status=NON_COMPLIANT"), (table["total"], len(table["rows"]), table.get("link")))

print(f"{passed} passed, {len(failures)} failed")
print("\n".join(failures))
sys.exit(1 if failures else 0)
