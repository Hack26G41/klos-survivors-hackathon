#!/usr/bin/env python3
"""Independent recalculation of the baseline from the raw participant files (FD sections 3.3-3.7), sharing no code with the app.
Usage: python3 scripts/golden.py <Participants folder>   -> prints the figures as JSON. Needs openpyxl."""
import collections, csv, datetime as dt, json, re, sys
from pathlib import Path
import openpyxl

REF, FROM = dt.date(2026, 12, 10), dt.date(2026, 1, 1)
ALIAS = {"AZQORE BPO": "AZQORE", "CAIWE Client Data": "CAIWM", "CAA - OneShot": "One Shot"}
RULES = [("KLx_Int", "Corporate Services", "head of|codir", "CS - Risk (HeadOf)"), ("KLx_Int", "Corporate Services", "risk.*assistant", "CS - Risk (Assistant)"),
         ("KLx_Int", "CACIB", "prm", "PRM CACIB"), ("KLx_Int", "*", "head of|prm|sourcing|facilities|procurement", "HeadOf+PRM+Sourcing+Facilities+Procurement"),
         ("KLx_Int", "Corporate Services", ".*", "CS-All"), ("KLx_Int", "CACIB", ".*", "Operational CACIB"), ("KLx_Int", "*", ".*", "Operational (w/o CACIB)"),
         ("KLx_Ext", "CACIB", ".*", "KLx-ext CACIB"), ("KLx_Ext", "*", ".*", "KLx-ext (W/o CACIB)")]


def day(v):
    if v is None or v == "": return None
    if isinstance(v, dt.datetime): return v.date()
    if isinstance(v, dt.date): return v
    s = str(v).strip()
    for f in ("%Y-%m-%d", "%Y-%m-%d %H:%M:%S", "%d/%m/%Y", "%d/%m/%Y %H:%M", "%m/%d/%y, %I:%M %p"):
        try: return dt.datetime.strptime(s, f).date()
        except ValueError: pass
    raise ValueError("date " + s)


def num(v):
    s = str(v or "").strip().replace(",", ".").rstrip("%")
    return float(s) if s else None


class Data:
    def __init__(self, root):
        self.ref_dir, self.comp = Path(root) / "01_Reference_Datasets", Path(root) / "02_Complementary_Datasets"

    def csv(self, name, delim=","):
        path = next(self.comp.glob(name), None) or next(self.ref_dir.glob(name))
        with open(path, encoding="utf-8-sig", newline="") as f: return list(csv.DictReader(f, delimiter=delim))

    def sheet(self, name):
        rows = list(openpyxl.load_workbook(next(self.ref_dir.glob(name)), read_only=True).worksheets[0].iter_rows(values_only=True))
        return [dict(zip(rows[0], r)) for r in rows[1:] if any(x is not None for x in r)]


def low(v): return str(v or "").strip().lower()


def load_people(d):
    people = [p for p in d.sheet("KLx360*.xlsx") if p.get("Full Name")]
    by = collections.defaultdict(set)
    def index(p):
        for k in ("Email K Lx", "Email", "Client Email"):
            if low(p.get(k)): by[low(p.get(k))].add(id(p))
    for p in people: index(p)
    person = {id(p): p for p in people}
    # movements, once each
    for m in d.csv("Employee_Movements.csv"):
        if day(m["EffectiveDate"]) > REF: continue
        before, after = json.loads(m["BeforeJSON"] or "{}"), json.loads(m["AfterJSON"] or "{}")
        hits = by.get(low(m["EmployeeEmailBefore"]), set()) | by.get(low(after.get("Email K Lx")), set())
        if len(hits) == 1: p = person[next(iter(hits))]
        else:
            p = {}; person[id(p)] = p; people.append(p)
        if low(m["EmployeeEmailBefore"]): by[low(m["EmployeeEmailBefore"])].add(id(p))
        p.update(after); index(p)
    # historical aliases through PersonReference
    for h in d.csv("Employee_Contract_History.csv"):
        hits = by.get(low(h["PersonReference"]), set())
        if len(hits) == 1:
            for k in ("Email K Lx", "Email", "Client Email"):
                if low(h.get(k)): by[low(h[k])] |= hits
    return people, {k: person[next(iter(v))] for k, v in by.items() if len(v) == 1}


def truth(v): return v is True or low(v) == "true"


def active(p, ref=REF):
    start, end = day(p.get("Entry Date")), day(p.get("Leave Date"))
    return truth(p.get("Is Active")) and (start is None or start <= ref) and (end is None or end > ref)


def bu_of(p):
    raw = str(p.get("Business Unit") or "").strip()
    first = re.split(r"[;|]", raw)[0].strip()
    return ALIAS.get(first, first) or None


def category(p): return "KLx_Int" if low(p.get("Employee Type")) == "internal" else "KLx_Ext"


def activities(d, cat_by_content):
    """(email, course id or None, progress 0-100, completion date, activity date, hours, request id)"""
    out, bad = [], 0
    for r in d.csv("*Extract_IFCAM*.csv", ";"):
        done = day(r["Date de la première complétude"]) or day(r["1ère complétude"])
        mins = num(r["Temps passé (min)"])
        out.append((low(r["Email address"]), cat_by_content.get(("IFCAM", r["Grouping code"].strip())) or cat_by_content.get(("IFCAM", r["Code"].strip())),
                    100 if done else num(r["Progression %"]), done, day(r["Dernier accès"]) or done or day(r["Start of registration"]),
                    None if mins is None else mins / 60, "", "IFCAM", day(r["End of registration"])))
    for r in d.csv("LinkedIn*.csv"):
        done, pct = day(r["Completed At (PST/PDT)"]), num(r["Percent Completed"])
        viewed = r["Hours Viewed (LinkedIn Learning and Organization Content Only)"].strip()
        hours = None if not viewed else sum(float(x) / 60 ** i for i, x in enumerate(viewed.split(":")))
        last = day(r["Last Viewed During Time Range (PST/PDT)"])
        out.append((low(r["Email"]), cat_by_content.get(("LinkedIn", r["Content ID"].strip())), pct, done or (last if pct == 100 else None),
                    last or done or day(r["Started (PST/PDT)"]), hours, "", "LinkedIn", None))
    for r in d.csv("Pluralsight*.csv"):
        frac, when = num(r["CompletionPercentage"]), day(r["LastViewDate"])
        if frac is not None and not 0 <= frac <= 1: bad += 1; frac = None
        out.append((low(r["Email"]), cat_by_content.get(("Pluralsight", r["ContentId"].strip())), None if frac is None else frac * 100,
                    when if frac == 1 else None, when, num(r["TotalHours"]), "", "Pluralsight", None))
    for r in d.csv("Supplementary_Learning_Activity.csv"):
        done, pct, act = day(r["CompletionDate"]), num(r["ProgressPercent"]), day(r["ActivityDate"])
        out.append((low(r["EmployeeEmail"]), r["CourseID"], pct, done or (act if pct == 100 else None), act, num(r["Hours"]), r["RequestID"].strip(), r["Provider"], None))
    return out, bad


def compute(root, ref=REF, keep=lambda p: True):
    """keep narrows the population the way a business unit, category or employee filter does."""
    d = Data(root)
    people, mail = load_people(d)
    catalogue = {r["CourseID"]: r for r in d.csv("Training_Catalogue.csv")}
    by_content = {(r["Provider"], r["ProviderContentID"].strip()): r["CourseID"] for r in catalogue.values()}
    supported = {r["BU KLx 360"].strip() for r in d.sheet("Referencial*.xlsx")}
    groups = {}
    for r in d.sheet("IFCAM_PIFOR*.xlsx"):
        vals = list(r.values()); groups[vals[1].strip()] = [c.strip() for c in vals[2].split("|") if c.strip()]
    mapping = {r["PIFORCode"]: (r["CourseID"], int(r["InitialDeadlineDays"])) for r in d.csv("PIFOR_Course_Mapping.csv")}
    acts, _ = activities(d, by_content)
    mine = collections.defaultdict(list)
    for a in acts:
        if a[0] in mail: mine[id(mail[a[0]])].append(a)
    mandatory = collections.defaultdict(list)
    for r in d.csv("Training_Assignments.csv"):
        if r["Type"] == "Mandatory" and low(r["EmployeeEmail"]) in mail: mandatory[id(mail[low(r["EmployeeEmail"])])].append((r["CourseID"], day(r["TargetDate"])))
    certs = collections.defaultdict(list)
    for r in d.csv("Certifications.csv"):
        if truth(r["RoleRelevant"]) and r["ValidationState"] == "Validated" and low(r["EmployeeEmail"]) in mail:
            certs[id(mail[low(r["EmployeeEmail"])])].append(day(r["ExpirationDate"]))

    per_person, counts, emp = {}, collections.Counter(), collections.Counter()
    for p in people:
        if not active(p, ref) or not keep(p): continue
        bu, due = bu_of(p), collections.defaultdict(list)
        if bu in supported:
            role = str(p.get("Role") or "")
            group = next((g for c, b, rx, g in RULES if c == category(p) and b in ("*", bu) and re.search(rx, role, re.I)), None)
            for code in groups.get(group, []):
                if code not in mapping: continue
                course, days = mapping[code]
                ends = [a[8] for a in mine[id(p)] if a[1] == course and a[7] == "IFCAM" and a[8]]
                base = day(p.get("Internalization Date")) or day(p.get("Entry Date"))
                due[course].append(min(ends) if ends else base + dt.timedelta(days) if base else None)
        for course, target in mandatory[id(p)]: due[course].append(target)
        statuses = []
        for course, dates in due.items():
            deadline = min((x for x in dates if x), default=None)
            done = [a[3] for a in mine[id(p)] if a[1] == course and a[3] and a[3] <= ref]
            hours = num(catalogue.get(course, {}).get("DurationHours"))
            window = 30 if hours is not None and hours > 20 else 15
            statuses.append("COMPLIANT" if done else "NON_COMPLIANT" if deadline and deadline < ref else
                            "AT_RISK" if deadline and ref >= deadline - dt.timedelta(window) else "COMPLIANT")
        for expiry in certs[id(p)]:
            statuses.append("NON_COMPLIANT" if expiry < ref else "AT_RISK" if ref >= expiry - dt.timedelta(60) else "COMPLIANT")
        status = ("NON_COMPLIANT" if "NON_COMPLIANT" in statuses else "UNRESOLVED" if bu not in supported else
                  "AT_RISK" if "AT_RISK" in statuses else "COMPLIANT" if statuses else "NOT_APPLICABLE")
        counts.update(statuses); emp[status] += 1
        per_person[low(p.get("Email K Lx") or p.get("Email"))] = (status, collections.Counter(statuses))

    pop = {id(p) for p in people if active(p, ref) and keep(p)}
    inside = [(mail[a[0]], a) for a in acts if a[0] in mail and id(mail[a[0]]) in pop and a[4] and FROM <= a[4] <= ref]
    requests = [r for r in d.csv("Training_Requests.csv") if low(r["EmployeeEmail"]) in mail and id(mail[low(r["EmployeeEmail"])]) in pop and FROM <= day(r["RequestDate"]) <= ref]
    approved = [r for r in requests if r["State"] == "Approved"]
    linked = {a[6] for a in acts if a[6] and ((a[2] or 0) > 0 or (a[5] or 0) > 0 or a[3])}
    obligations = sum(counts.values())
    concerned = emp["COMPLIANT"] + emp["AT_RISK"] + emp["NON_COMPLIANT"]
    return {
        "activeEmployees": len(pop),
        "obligations": obligations, "obligationsByStatus": dict(counts), "obligationRateNumerator": obligations - counts["NON_COMPLIANT"],
        "employeesByStatus": dict(emp), "employeeRateNumerator": concerned - emp["NON_COMPLIANT"], "employeeRateDenominator": concerned,
        "trainingRequests": len(requests), "approvedRequests": len(approved), "implementedTrainings": sum(r["RequestID"] in linked for r in approved),
        "activityRecords": len(inside), "totalHours": round(sum(a[5] or 0 for _, a in inside), 4),
        "individualParticipations": len({(id(p), a[1]) for p, a in inside}),
        "perPerson": per_person,
    }


def ifcam(root, ref=REF):
    """The expected 28-column directory and the change keys (FD 3.5, 3.9, 3.10)."""
    d = Data(root)
    people, mail = load_people(d)
    head = list(openpyxl.load_workbook(next(d.ref_dir.glob("DetailsColonnes*.xlsx")), read_only=True).worksheets[0].iter_rows(values_only=True))[0]
    cols = [c for c in head[1:] if c]
    rename = {"ExternalID": "ExternalId", "Email": "Mail", "JobStartedOn": "JobStartedOn#", "ManagerExternalId": "ManagerExternalId#", "DomainStartedOn": "DomainStartedOn#",
              "StartedOn": "StartedOn#", "FinishedOn": "FinishedOn#", "OptionalEnumField42": "OptionalEnumField4#"}
    tokens = lambda v: "|".join(sorted({t.strip() for t in str(v or "").split("|") if t.strip()}))
    def normalise(row):
        r = {c: str(row.get(c) or "").strip() for c in cols}
        r.update({"PasswordClear!": "", "OptionalField5": "", "ImportName": "Generic", "Language!": r["Language!"] if r["Language!"] in ("1", "2") else "2",
                  "OptionalField4#": tokens(r["OptionalField4#"])})
        return r
    baseline = [normalise({rename.get(k, k): v for k, v in row.items()}) for row in d.csv("generic_KLx*.csv", ";")]
    structure = {r["BU KLx 360"].strip(): r["Structure Name"].strip() for r in d.sheet("Referencial*.xlsx")}
    groups = {}
    for r in d.sheet("IFCAM_PIFOR*.xlsx"):
        v = list(r.values()); groups[v[1].strip()] = tokens(v[2])
    link, taken = {}, set()
    for row in baseline:
        p = mail.get(low(row["Mail"])) or mail.get(low(row["Login"]))
        if p is not None and id(p) not in taken: link[row["ExternalId"]] = p; taken.add(id(p))
    code_of = lambda p: str(p.get("Internal KLx") or "").strip() or str(p.get("External KLx") or "").strip()
    fmt = lambda v: day(v).strftime("%d/%m/%Y")
    pifor = lambda p: next((groups.get(g, "") for c, b, rx, g in RULES if c == category(p) and b in ("*", bu_of(p)) and re.search(rx, str(p.get("Role") or ""), re.I)), "") if bu_of(p) in structure else ""
    def current(r, p):
        address = str(p.get("Email K Lx") or p.get("Email") or "").strip()
        if address: r["Login"] = r["Mail"] = address
        parts = str(p.get("Full Name") or "").split(None, 1)
        if parts: r["FirstName"], r["LastName"] = parts[0], parts[1] if len(parts) > 1 else ""
        if code_of(p): r["Code"] = code_of(p)
        if str(p.get("Job Title") or "").strip(): r["PositionTitle"] = str(p["Job Title"]).strip()
        start = p.get("Internalization Date") or p.get("Entry Date")
        if start: r["JobStartedOn#"] = fmt(start)
        r["Category"] = category(p)
    out, rows_people = [], []
    for row in baseline:
        p, r = link.get(row["ExternalId"]), dict(row)
        if p is not None and not active(p, ref): continue
        if p is not None:
            current(r, p)
            if bu_of(p) in structure: r["Structures.Structure.ExternalId"] = structure[bu_of(p)]; r["OptionalField4#"] = pifor(p)
            r["Import_CodeProfils"] = r["Import_CodeProfils"] or "Apprenant"
        out.append(r); rows_people.append(p)
    new = []
    for p in people:
        if id(p) in taken or not active(p, ref) or not code_of(p) or bu_of(p) not in structure: continue
        r = {c: "" for c in cols}
        current(r, p)
        g = {"male": "1", "female": "2"}.get(low(p.get("Gender")), "")
        r.update({"ExternalId": "NEW-" + code_of(p), "Import_DomainExternalId": "462", "Import_CodeProfils": "Apprenant", "Prefix": g, "Gender": g,
                  "BornOn": fmt(p["Date Of Birth"]) if p.get("Date Of Birth") else "", "Language!": "2", "OptionalEnumField4#": "1", "ImportName": "Generic",
                  "Structures.Structure.ExternalId": structure[bu_of(p)], "OptionalField4#": pifor(p)})
        new.append((r["ExternalId"], r, p))
    for _, r, p in sorted(new, key=lambda x: x[0]): out.append(r); rows_people.append(p)
    ids = {r["ExternalId"] for r in out}
    id_of = {id(p): r["ExternalId"] for r, p in zip(out, rows_people) if p is not None}
    fallback = next((p for r, p in zip(out, rows_people) if r["ExternalId"] == "I9000035"), None)
    for r, p in zip(out, rows_people):
        if p is None:
            if r["ManagerExternalId#"] not in ids: r["ManagerExternalId#"] = ""
            continue
        boss = mail.get(low(p.get("Manager Email")))
        chosen = id_of.get(id(boss)) if boss is not None and boss is not p and active(boss, ref) else None
        if not chosen: chosen = "I9000035" if fallback is not None and r["ExternalId"] != "I9000035" and active(fallback, ref) else ""
        r["ManagerExternalId#"] = chosen
    by_id, position = {r["ExternalId"]: r for r in out}, {r["ExternalId"]: i for i, r in enumerate(out)}
    for r in out:
        path, cur = [], r["ExternalId"]
        while cur and cur not in path: path.append(cur); cur = by_id[cur]["ManagerExternalId#"]
        if cur: by_id[min(path[path.index(cur):], key=position.get)]["ManagerExternalId#"] = ""
    before = {r["ExternalId"]: r for r in baseline}
    changes = {(k, "Removed", "*") for k in before if k not in ids} | {(k, "Added", "*") for k in ids if k not in before}
    changes |= {(r["ExternalId"], "Modified", c) for r in out if r["ExternalId"] in before for c in cols if r[c] != before[r["ExternalId"]][c]}
    return cols, out, changes


if __name__ == "__main__":
    out = compute(sys.argv[1]); out.pop("perPerson")
    print(json.dumps(out, indent=2, sort_keys=True))
