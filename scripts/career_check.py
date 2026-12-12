#!/usr/bin/env python3
"""Checks the career features (skills map, career path, workforce view, onboarding, course drafts) against a FRESHLY initialised application.
Usage: scripts/career_check.py <Participants folder> [base-url]
Seniority counts and newcomers are recomputed from the raw HR file with scripts/golden.py, without any application code.
It changes data: run it on a throw-away database."""
import collections, json, math, os, subprocess, sys, urllib.request, urllib.error, uuid
import datetime as dt
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
import golden

ROOT = sys.argv[1]
BASE = (sys.argv[2] if len(sys.argv) > 2 else "http://localhost:8080") + "/api/v1"
PW = os.environ.get("KLX_DEMO_PASSWORD", "Demo!2026")
USERS = {"EMPLOYEE": "adriana.esteves.00279@example.invalid", "MANAGER": "adriana.ramos.01875@example.invalid",
         "TRAINING": "pedro.almeida.luar.00030@example.invalid", "FINANCE": "pedro.almeida.luar.00030@example.invalid"}
FW = json.loads((Path(__file__).parent.parent / "backend/src/main/resources/career/framework.json").read_text())
results = []


def check(area, what, ok, observed=""):
    results.append((area, what, bool(ok)))
    print(("PASS " if ok else "FAIL ") + f"{area}: {what}" + ("" if ok else f" -> {str(observed)[:220]}"))


def call(method, path, token=None, body=None):
    h = {"Content-Type": "application/json"}
    if token: h["Authorization"] = "Bearer " + token
    if method == "POST": h["Idempotency-Key"] = str(uuid.uuid4())
    req = urllib.request.Request(BASE + path, method=method, headers=h, data=json.dumps(body).encode() if body is not None else None)
    try:
        with urllib.request.urlopen(req, timeout=120) as r: data = r.read(); return r.status, json.loads(data) if data else None
    except urllib.error.HTTPError as e:
        data = e.read()
        try: return e.code, json.loads(data)
        except Exception: return e.code, data


def login(role):
    s, b = call("POST", "/auth/login", body={"login": USERS[role], "password": PW, "role": role}); assert s == 200, (role, s, b); return b["accessToken"]


def chat(token, text):
    conv = call("POST", "/assistant/conversations", token)[1]["id"]
    req = urllib.request.Request(f"{BASE}/assistant/conversations/{conv}/stream", method="POST", data=json.dumps({"message": text}).encode(),
                                 headers={"Content-Type": "application/json", "Authorization": "Bearer " + token})
    event, out = None, {}
    for line in urllib.request.urlopen(req, timeout=120):
        line = line.decode().rstrip("\n")
        if line.startswith("event:"): event = line[6:].strip()
        elif line.startswith("data:") and event in ("done", "error"): out = json.loads(line[5:])
    m = out.get("message", out)
    return {"text": m.get("content") or "", "cards": m.get("actions") or [], "tools": [x.get("tool") for x in (m.get("meta") or {}).get("steps", [])]}


E, M, T, F = (login(r) for r in ("EMPLOYEE", "MANAGER", "TRAINING", "FINANCE"))
G = golden.compute(ROOT)
base_kpis = call("GET", "/kpis", T)[1]

# ------------------------------------------------------------ the seniority mix, recomputed from the HR file
people, _ = golden.load_people(golden.Data(ROOT))
pos_of = {t.lower(): p for p in FW["positions"] for t in p["hrTitles"]}
fam = collections.defaultdict(collections.Counter); mapped = 0; actives = [p for p in people if golden.active(p)]
for p in actives:
    pos = pos_of.get(str(p.get("Job Title") or "").strip().lower())
    if not pos: continue
    mapped += 1; fam[pos["family"]][str(p.get("Seniority") or "").strip()] += 1
s, w = call("GET", "/skills/workforce", T)
check("Workforce", "people in scope equal the active population", s == 200 and w["people"] == G["activeEmployees"], (w.get("people"), G["activeEmployees"]))
check("Workforce", "people mapped to a position equal the recalculation", w["mapped"] == mapped, (w["mapped"], mapped))
got = {f["key"]: (f["junior"], f["experienced"], f["senior"]) for f in w["families"]}
want = {k: (c["Junior"], c["Expér."], c["Senior"]) for k, c in fam.items()}
check("Workforce", "junior / experienced / senior counts per family equal the recalculation", got == want, (got, want))
t = w["total"]
check("Workforce", "the senior share is seniors over mapped people", t["seniorShare"] == round(t["senior"] * 100 / t["headcount"]), t)
for f in w["families"] + w["positions"]:
    need = math.ceil(0.6 * f["headcount"] - 1e-9) - f["senior"]
    ok = f["seniorsNeeded"] == max(0, need) and (need <= 0 or f["promote"] + f["trainToSenior"] + f["hireSeniors"] == need)
    if not ok: break
check("Workforce", "seniors needed = ready + trained + hired, in every family and position", ok, f)
check("Workforce", "skills with no catalogue course are flagged (mainframe, mentoring)", {k["id"] for k in w["skills"] if k["noCourse"]} >= {"mainframe", "mentoring"}, [k["id"] for k in w["skills"] if k["noCourse"]])
s, w2 = call("GET", "/skills/workforce?targetSeniorShare=80", T)
check("Workforce", "a higher senior target changes the signal", w2["total"]["seniorsNeeded"] > 0 and w2["total"]["action"] != w["total"]["action"], w2["total"]["action"])
s, x = call("GET", "/skills/workforce?targetSeniorShare=150", T)
check("Workforce", "assumptions outside 0-100 % are refused", s == 422, s)
s, wm = call("GET", "/skills/workforce", M)
team = [e for e in call("GET", "/employees?size=100&activeOnly=true", M)[1]["items"]]
check("Workforce", "a Manager sees only direct reports", s == 200 and wm["people"] <= len(team) and wm["scope"] == "TEAM", (wm.get("people"), len(team)))

# ------------------------------------------------------------ career path
me = call("GET", "/career/plan", E)[1]
pos = next(p for p in FW["positions"] if p["id"] == me["current"]["id"])
check("Career", "the current position comes from the HR job title", me["currentFromHr"] and me["jobTitle"] in pos["hrTitles"], me["jobTitle"])
target = me["suggestedTargets"][0]
s, plan = call("GET", f"/career/plan?target={target}", E)
tskills = next(p for p in FW["positions"] if p["id"] == target)["skills"]
implied = pos["skills"][:round(FW["seniority"]["impliedShare"].get({"Senior": "Senior"}.get(me["seniority"], me["seniority"]), 0) * len(pos["skills"]))] if me["seniority"] == "Senior" else []
check("Career", "the plan lists exactly the target position's skills", [k["id"] for k in plan["skills"]] == tskills, [k["id"] for k in plan["skills"]])
check("Career", "a skill is only 'from your role' if the current position has it", all(k["state"] != "ROLE" or k["id"] in pos["skills"] for k in plan["skills"]))
missing = {k["name"] for k in plan["skills"] if k["state"] == "MISSING"}
covered = {n for c in plan["courses"] for n in c["skills"]} | {k["name"] for k in plan["uncoveredSkills"]}
check("Career", "every missing skill has a course or is reported as uncovered", missing == covered, (missing ^ covered))
check("Career", "no course is listed twice", len({c["id"] for c in plan["courses"]}) == len(plan["courses"]))
check("Career", "readiness is skills held over skills required", plan["readiness"] == round((len(tskills) - len(missing)) * 100 / len(tskills)), plan["readiness"])
before = len(call("GET", "/employees/me/courses", E)[1])
s, st = call("POST", "/career/plan/start", E, {"target": target})
check("Career", "starting saves a learning path", s == 200 and any(a["pathId"] == st["pathId"] for a in call("GET", "/learning-paths", E)[1]["assignments"]), st)
mine = call("GET", "/employees/me/courses", E)[1]
check("Career", "its free courses are enrolled and show on My training", len(mine) >= before + st["enrolled"] and st["enrolled"] > 0, (before, len(mine), st.get("enrolled")))
s, again = call("POST", "/career/plan/start", E, {"target": target})
check("Career", "starting again changes nothing", s == 200 and again["alreadyStarted"] and again["enrolled"] == 0, again)
s, op = call("POST", "/auth/login", body={"login": USERS["TRAINING"], "password": PW, "role": "EMPLOYEE"})   # a different person, signed in as an employee
if s == 200:
    check("Career", "another employee does not see this personal path", not [p for p in call("GET", "/learning-paths", op["accessToken"])[1]["paths"] if p["id"] == st["pathId"]])
check("Career", "the owner and Training see it", any(p["id"] == st["pathId"] for p in call("GET", "/learning-paths", E)[1]["paths"]) and any(p["id"] == st["pathId"] for p in call("GET", "/learning-paths", T)[1]["paths"]))
check("Career", "no approval request was created", not [r for r in call("GET", "/training-requests?size=100", E)[1]["items"] if r.get("source") == "APP"])
s, x = call("GET", f"/career/plan?target=no-such-position", E)
check("Career", "an unknown target is refused", s == 422, s)
outsider = next(e for e in call("GET", "/employees?size=100&activeOnly=true", T)[1]["items"] if e["id"] not in {m["id"] for m in team})
s, x = call("GET", f"/career/plan?employeeId={outsider['id']}", E)
check("Career", "an Employee cannot see someone else's plan", s == 404, s)
s, x = call("GET", f"/career/plan?employeeId={team[1]['id']}", M)
s2, y = call("GET", f"/career/plan?employeeId={outsider['id']}", M)
check("Career", "a Manager sees a direct report's plan, not others'", s == 200 and s2 == 404, (s, s2))

# ------------------------------------------------------------ onboarding
ref = dt.date(2026, 12, 10)
def start_of(p): return golden.day(p.get("Internalization Date")) or golden.day(p.get("Entry Date"))
newcomers = [p for p in actives if start_of(p) and ref - dt.timedelta(FW["onboarding"]["windowDays"]) < start_of(p) <= ref]
s, o = call("GET", "/onboarding", T)
check("Onboarding", "newcomers equal the recalculation from the HR file", s == 200 and o["total"] == len(newcomers), (o.get("total"), len(newcomers)))
check("Onboarding", "nobody has onboarding on a clean load", o["notAssigned"] == o["total"])
s, tp = call("GET", "/onboarding/paths", T)
core = FW["onboarding"]["core"]
check("Onboarding", "every onboarding path starts with the same company basics", all([m["courseId"] for m in t["modules"][:len(core)]] == core for t in tp), [t["name"] for t in tp][:3])
s, om = call("GET", "/onboarding", M)
s, a = call("POST", "/onboarding/assign", M, {"employeeIds": [r["employeeId"] for r in om["newcomers"]] + [outsider["id"]]})
check("Onboarding", "a Manager assigns onboarding to their newcomers only", s == 200 and a["assigned"] == om["notAssigned"] and a["skipped"] >= 1, a)
s, a2 = call("POST", "/onboarding/assign", M, {})
check("Onboarding", "assigning again creates nothing", a2["assigned"] == 0, a2)
check("Onboarding", "each newcomer is notified once", subprocess.run(["psql", "-h", "/tmp", "-U", "postgres", "-d", "klx", "-Atc", "select count(*), count(distinct recipient_employee_id) from notification where type = 'LEARNING_PATH_ASSIGNED'"],
      capture_output=True, text=True).stdout.strip() == f"{om['notAssigned']}|{om['notAssigned']}")
s, after = call("GET", "/onboarding", M)
check("Onboarding", "assigned newcomers show their path and progress", all(r["assigned"] and r["progress"] is not None for r in after["newcomers"]), after["newcomers"][:1])

# ------------------------------------------------------------ course drafts
s, d = call("POST", "/skills/devops/drafts", T, {})
check("Drafts", "a skill the catalogue covers gets existing courses, not a draft", s == 200 and d["draft"] is None and d["existing"], d.get("note"))
s, d = call("POST", "/skills/mainframe/drafts", T, {})
draft = d.get("draft") or {}
check("Drafts", "an uncovered skill gets a draft, saved inactive", s == 200 and draft.get("status") == "AWAITING_REVIEW", d)
s, again = call("POST", "/skills/mainframe/drafts", T, {})
check("Drafts", "drafting again while one waits for review returns the same draft", again.get("alreadyDrafted") and again["draft"]["id"] == draft["id"], again.get("note"))
check("Drafts", "the skill shows a draft awaiting review", [k for k in call("GET", "/skills/workforce", T)[1]["skills"] if k["id"] == "mainframe"][0]["draftPending"])
check("Drafts", "Employees cannot find a draft", call("GET", "/courses?q=Mainframe", E)[1]["total"] == 0)
s, x = call("POST", f"/skills/drafts/{draft['id']}/reject", T, {"reason": ""})
check("Drafts", "rejecting needs a reason", s == 422, s)
s, x = call("POST", f"/skills/drafts/{draft['id']}/publish", T)
check("Drafts", "publishing makes it a catalogue course for the skill", s == 200 and x["status"] == "PUBLISHED" and call("GET", "/courses?q=Mainframe", E)[1]["total"] == 1, x)
w3 = call("GET", "/skills/workforce", T)[1]
check("Drafts", "the skill is no longer flagged as uncovered", not [k for k in w3["skills"] if k["id"] == "mainframe" and k["noCourse"]])
s, x = call("POST", f"/skills/drafts/{draft['id']}/publish", T)
check("Drafts", "a published draft cannot be published again", s == 422, s)
check("Drafts", "drafting and publishing are audited", call("GET", "/audit?action=COURSE_DRAFTED", T)[1]["total"] >= 1 and call("GET", "/audit?action=COURSE_DRAFT_PUBLISHED", T)[1]["total"] >= 1)

# ------------------------------------------------------------ access
for role, tok, method, path in (("Employee", E, "GET", "/skills/workforce"), ("Employee", E, "GET", "/onboarding"), ("Employee", E, "GET", "/skills/drafts"),
                                ("Employee", E, "POST", "/skills/mentoring/drafts"), ("Manager", M, "POST", "/skills/mentoring/drafts"), ("Manager", M, "GET", "/skills/drafts"),
                                ("Finance", F, "GET", "/skills/workforce"), ("Finance", F, "GET", "/career/plan"), ("Training", T, "POST", "/career/plan/start")):
    s, _ = call(method, path, tok, {} if method == "POST" else None)
    check("Access", f"{role} cannot {method} {path}", s == 403, s)

# ------------------------------------------------------------ assistant
for tok, role, q, tool, card in ((E, "Employee", "I want to become a team lead", "plan_career_path", "START_CAREER_PATH"), (E, "Employee", "what is my career path?", "plan_career_path", None),
                                 (M, "Manager", "onboard my new joiners", "get_onboarding_status", None), (T, "Training", "should we hire seniors or train people?", "get_workforce_summary", "DRAFT_COURSE"),
                                 (T, "Training", "which skills have no course?", "get_skill_gaps", "DRAFT_COURSE"), (T, "Training", "set up onboarding for newcomers", "get_onboarding_status", "ASSIGN_ONBOARDING"),
                                 (T, "Training", "Quelles compétences n'ont aucun cours ?", "get_skill_gaps", None)):
    a = chat(tok, q)
    check("Assistant", f"{role}: {q}", tool in a["tools"] and (card is None or card in [c["kind"] for c in a["cards"]]) and len(a["text"]) > 20, (a["tools"], [c["kind"] for c in a["cards"]], a["text"][:120]))
a = chat(T, "Quelles compétences n'ont aucun cours ?")
check("Assistant", "answers in French when asked in French", "compétence" in a["text"].lower(), a["text"][:120])

# ------------------------------------------------------------ the baseline is untouched
k = call("GET", "/kpis", T)[1]
check("Baseline", "compliance and KPIs are unchanged by career paths, onboarding and drafts",
      (k["compliance"]["obligationRate"], k["compliance"]["employeeRate"], k["trainingRequests"]) == (base_kpis["compliance"]["obligationRate"], base_kpis["compliance"]["employeeRate"], base_kpis["trainingRequests"]))

passed = sum(r[2] for r in results)
print(f"{passed} passed, {len(results) - passed} failed")
sys.exit(0 if passed == len(results) else 1)
