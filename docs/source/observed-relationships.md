# Observed source relationships

These controls describe the supplied rows before movement or historical alias reconciliation. They are diagnostics for implementation and do not represent the final business baseline.

| Check | Result |
|---|---|
| Current HR aliases shared by more than one person | 0 |
| 20261118_Extract_IFCAM - Copia.csv direct HR email candidates | 3837 unique, 33 absent, 0 ambiguous |
| LinkedIn_LearnerDetail_30Sep2026-31Oct2026.csv direct HR email candidates | 603 unique, 0 absent, 0 ambiguous |
| Pluralsight_CourseSummary_202610.csv direct HR email candidates | 67 unique, 0 absent, 0 ambiguous |
| Training_Approvals.csv RequestID → Training_Requests.csv | 160 present, 0 missing targets, 0 blank |
| Training_Assignments.csv CourseID → Training_Catalogue.csv | 300 present, 0 missing targets, 0 blank |
| Training_Requests.csv CourseID → Training_Catalogue.csv | 100 present, 0 missing targets, 0 blank |
| Learning_Paths.csv CourseID → Training_Catalogue.csv | 5 present, 0 missing targets, 0 blank |
| Learning_Path_Assignments.csv PathID → Learning_Paths.csv | 30 present, 0 missing targets, 0 blank |
| Supplementary_Learning_Activity.csv RequestID → Training_Requests.csv | 40 present, 0 missing targets, 150 blank |
| Supplementary_Learning_Activity.csv CourseID → Training_Catalogue.csv | 190 present, 0 missing targets, 0 blank |
| PIFOR_Course_Mapping.csv CourseID → Training_Catalogue.csv | 13 present, 0 missing targets, 0 blank |
| Movement BeforeJSON JSON keys | Business Unit, Email K Lx, Employee Type, Entry Date, External KLx, Internal KLx, Internalization Date, Is Active, Job Title, Leave Date, Manager, Manager Email, Role, Team |
| Movement AfterJSON JSON keys | Business Unit, Date Of Birth, Email K Lx, Employee Type, Entry Date, External KLx, Full Name, Gender, Internal KLx, Internalization Date, Is Active, Job Title, Leave Date, Manager, Manager Email, Organization, Role, Short Name, Team |
