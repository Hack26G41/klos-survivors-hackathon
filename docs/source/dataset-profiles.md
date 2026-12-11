# Observed dataset schemas

Profiles were computed from every supplied CSV and XLSX. Counts exclude header rows. CSV types describe lexical patterns only. The import adapters use the domain types in the ingestion design. Unique counts are observations and do not establish business keys.

## 20261118_Extract_IFCAM - Copia.csv

SHA-256 `a7c1064946f5a8b0edde936d45d2c3ce30bc45605134daf15070263ec0e849f1`.
UTF-8 BOM, delimiter `;`. Row widths {44: 3870}.

### CSV

3870 rows, 44 columns.

| Header | Observed types and counts | Distinct nonblank |
|---|---|---:|
| ExternalId | text: 3870 | 195 |
| Employee code | text: 3870 | 195 |
| ID | text: 3870 | 195 |
| Last Name | text: 3870 | 20 |
| First name | text: 3870 | 57 |
| Date of Job entry - UTC Date | blank: 1104, slash date: 2766 | 73 |
| Date archivage | blank: 2750, slash date: 1120 | 33 |
| PresenceWitness | text: 3870 | 2 |
| Eligibility | blank: 16, text: 3854 | 18 |
| Email address | text: 3870 | 195 |
| Contrat | blank: 3870 | 0 |
| Poste | text: 3870 | 5 |
| Domaine | text: 3870 | 1 |
| Str. niv 3 | text: 3870 | 14 |
| Str. niv 4 | blank: 3870 | 0 |
| Str. niv 5 | blank: 3870 | 0 |
| Str. niv 6 | blank: 3870 | 0 |
| Str. niv 7 | blank: 3870 | 0 |
| Manager | blank: 961, text: 2909 | 12 |
| N+2 | blank: 3184, text: 686 | 2 |
| Code | text: 3870 | 62 |
| Grouping code | text: 3870 | 42 |
| Formation | text: 3870 | 62 |
| Version | blank: 2979, integer text: 891 | 23 |
| Learning mode | text: 3870 | 2 |
| Import Name | blank: 3870 | 0 |
| ExternalId (Import code) | blank: 3870 | 0 |
| Session | text: 3870 | 318 |
| Session créée par | text: 3870 | 26 |
| Modalité d'inscription | text: 3870 | 2 |
| Start of registration | slash date: 3870 | 226 |
| End of registration | slash date: 3870 | 219 |
| Nbre mails | integer text: 3870 | 6 |
| Success | blank: 2130, text: 1740 | 2 |
| Date de la première complétude | blank: 1940, text: 1930 | 1922 |
| Meilleur score % | blank: 2688, decimal text: 1182 | 46 |
| 1er succès | blank: 2131, slash date: 1739 | 514 |
| Progression % | blank: 1760, decimal text: 2110 | 28 |
| 1ère complétude | blank: 1940, slash date: 1930 | 562 |
| Temps passé (min) | blank: 1769, decimal text: 8, integer text: 2093 | 324 |
| Durée estimée (en minutes) | integer text: 3870 | 20 |
| Nbre accès | blank: 1761, integer text: 2109 | 47 |
| Dernier accès | blank: 1761, slash date: 2109 | 591 |
| Nbre d'inscriptions | integer text: 3870 | 1 |
- Format example for `Date of Job entry - UTC Date` is `01/10/2023`.
- Format example for `Date archivage` is `20/05/2025`.
- Format example for `Date de la première complétude` is `15/12/2023 15:29`.
- Format example for `Temps passé (min)` is `64`.
- Format example for `Durée estimée (en minutes)` is `25`.

## DetailsColonnes_FichierFluxAnnuaireIFCAM.xlsx

SHA-256 `5a559e82071859974fe5fccdb72c0edbe625086ee30819c5c7d933a8e5d9574d`.

### Utilisateurs

7 rows, 28 columns.

| Header | Observed types and counts | Distinct nonblank |
|---|---|---:|
| ExternalId | blank: 1, int: 1, text: 5 | 6 |
| Login | blank: 1, int: 1, text: 5 | 6 |
| LastName | blank: 3, int: 1, text: 3 | 4 |
| FirstName | blank: 3, int: 1, text: 3 | 4 |
| Mail | blank: 2, int: 1, text: 4 | 5 |
| Import_DomainExternalId | blank: 2, int: 1, text: 4 | 5 |
| Structures.Structure.ExternalId | blank: 3, int: 1, text: 3 | 4 |
| Import_CodeProfils | blank: 1, int: 1, text: 5 | 6 |
| Prefix | blank: 1, int: 1, text: 5 | 6 |
| PositionTitle | blank: 3, int: 1, text: 3 | 4 |
| JobStartedOn# | blank: 2, int: 1, text: 4 | 5 |
| Category | blank: 1, int: 1, text: 5 | 6 |
| ManagerExternalId# | blank: 3, int: 1, text: 3 | 4 |
| Code | blank: 2, int: 1, text: 4 | 5 |
| PasswordClear! | blank: 2, int: 1, text: 4 | 5 |
| Gender | blank: 1, int: 1, text: 5 | 6 |
| BornOn | blank: 2, int: 1, text: 4 | 5 |
| DomainStartedOn# | blank: 2, int: 1, text: 4 | 5 |
| StartedOn# | blank: 2, int: 1, text: 4 | 5 |
| FinishedOn# | blank: 2, int: 1, text: 4 | 5 |
| Language! | blank: 1, int: 1, text: 5 | 6 |
| OptionalField1 | blank: 2, int: 1, text: 4 | 5 |
| OptionalField2 | blank: 3, int: 1, text: 3 | 4 |
| OptionalField3 | blank: 3, int: 1, text: 3 | 4 |
| OptionalField4# | blank: 3, int: 1, text: 3 | 4 |
| OptionalEnumField4# | blank: 1, int: 1, text: 5 | 6 |
| OptionalField5 | blank: 2, int: 1, text: 4 | 5 |
| ImportName | blank: 2, int: 1, text: 4 | 5 |

Matrix cells B:AC in header order

- **ExternalId** — 1 / Cet identifiant permet la relation entre le SI et la plateforme Syfadis Il doit être unique et immuable / X / Obligatoire / Identifiant Groupe IUG / Chaine de longueur Max 250 Caractères
- **Login** — 2 / Identifiant de connexion de la personne sur la plateforme Syfadis / X / Obligatoire / IUG ou matricule étendu par le code société  / Chaine de longueur Max 250 Caractères
- **LastName** — 3 / Nom du collaborateur / Obligatoire / Chaine de longueur Max 250 Caractères
- **FirstName** — 4 / Prénom du collaborateur / Obligatoire / Chaine de longueur Max 250 Caractères
- **Mail** — 5 / eMail professionnel / X / Obligatoire / Chaine de longueur Max 250 Caractères
- **Import_DomainExternalId** — 6 / Identifiant du domaine de l'utilisateur (externalId)   / Obligatoire/Automatiqe / Chaine de longueur Max 250 Caractères / Si vide complété avec l'externalId définir dans le fichier de config SysBatch de l'entité en cours de traitement
- **Structures.Structure.ExternalId** — 7 / Identifiant de la structure de l'utilisateur (externalId)   / Obligatoire / Chaine de longueur Max 250 Caractères
- **Import_CodeProfils** — 8 / Profil Syfadis du collaborateur.  / Obligatoire/Automatique / "Apprenant" pour tous et "Manager" pour les managers. / Chaine de longueur Max 50 Caractères / Si vide complété en auto avec "Apprenant"
- **Prefix** — 9 / Civilité de l'utilisateur / Recommandé/Automatique / 1 = Monsieur 2= Madame 3 = Mademoiselle / Numérique entier /  Transco possible: M => 1 F => 2 Mr => 1 Mme => 2 Mlle => 3 Monsieur => 1 Madame => 2 Mademoiselle => 3  Si vide, alors remplie avec la valeur transcodé du gender
- **PositionTitle** — 10 / Intitulé du poste occupé / Recommandé / Chaine de longueur Max 250 Caractères
- **JobStartedOn#** — 11 / Date d'entrée dans le poste / Recommandé / dd/MM/yyyy / Date et heure
- **Category** — 12 / Type de Contract / Recommandé / 1 = CDD 2 = CDI 3 = Stagiaire 4 = CDI Pré-embauche 5 = Contrat d'apprentissage 6 = Contrat de professionnalisation 7 = Stage 8 = VIE 9 = Mandataires Sociaux 100 = ETD Contrat étudiant 101 = MAD / Numérique entier / Transco possible: CDD => 1 CDI => 2 CDI Pré-embauche => 4 Contrat d'apprentissage => 5 Contrat de professionnalisation => 6 Stage => 7 VIE => 8 Mandataires Sociaux => 9 ETD => 100 MAD => 101
- **ManagerExternalId#** — 13 / Identifiant du manager (externalid) / Recommandé / Chaine de longueur Max 250 Caractères
- **Code** — 14 / Matricule de l'utilisateur / Recommandé/Automatique / Chaine de longueur Max 250 Caractères / Si vide complété avec l'ExternalId
- **PasswordClear!** — 15 / Mot de passe de 1er connection (Changé par l'utilisateur lors du premier accès) / Recommandé/Automatique / Chaine de longueur Max 250 Caractères / Si vide complété avec le login
- **Gender** — 16 / Sexe de l'utilisateur / Recommandé / 1 = Masculin  2 = Féminin  / Numérique entier / Transco possible M => 1 F => 2 Masculin => 1 Féminin => 2 Feminin = > 2
- **BornOn** — 17 / Date de naissance / Recommandé / dd/MM/yyyy / Date et heure
- **DomainStartedOn#** — 18 / Date d'entrée dans l'entité / Facultatif / dd/MM/yyyy / Date et heure
- **StartedOn#** — 19 / Date d'entrée  dans le groupe / Facultatif / dd/MM/yyyy / Date et heure
- **FinishedOn#** — 20 / Date de sortie du groupe / Facultatif / dd/MM/yyyy / Date et heure
- **Language!** — 21 / Langue maternel de l'utilisateur / Facultatif / 1 = français 2 = anglais 3 = espagnol 4 = allemand / Numérique entier / Transco possible: français => 1 anglais => 2 espagnol => 3 allemand => 4 Fr => 1 En => 2
- **OptionalField1** — 22 / Statut de l'utilisateur (actif/inactif) / Facultatif / Valeur fixé par IFCAM: - actif - inactif / Chaine de longueur Max 3500 Caractères
- **OptionalField2** — 23 / ? / Facultatif / Chaine de longueur Max 3500 Caractères
- **OptionalField3** — 24 / ? / Facultatif / Chaine de longueur Max 3500 Caractères
- **OptionalField4#** — 25 / Eligibilité / Facultatif / Chaine de longueur Max 3500 Caractères
- **OptionalEnumField4#** — 26 / Présence / Facultatif / 0 = Absent 1 = Présent / Numérique entier / Transco possible: Absent => 0 Présent => 1
- **OptionalField5** — 27 / Id POP / Ajouté Automatiquement / Chaine de longueur Max 3500 Caractères / Récupérer de l'annuaire des idpop
- **ImportName** — 28 / Nom du flux / Ajouté Automatiquement / Chaine de longueur Max 250 Caractères / Complété avec la valeur fixe "Generic"

## IFCAM_PIFOR_Training_List_2026.xlsx

SHA-256 `3263bce60e876a6cfe57bcc90717c41d8f355431df52f5539d576045cb56ef07`.

### IFCAM PIFOR List

9 rows, 3 columns.

| Header | Observed types and counts | Distinct nonblank |
|---|---|---:|
| KLx Int or Ext | text: 9 | 2 |
| Trainings groups target | text: 9 | 9 |
| PIFOR training list to fullfil "annuaire" | text: 9 | 9 |

## KLx360_Employee_ 18 Nov 2026 15_15.xlsx

SHA-256 `63dba3ab45bed313717180b51bc7b6faec9ed9ae4f24b347a4133ddff89a05a9`.

### Sheet1

2360 rows, 34 columns.

| Header | Observed types and counts | Distinct nonblank |
|---|---|---:|
| Full Name | text: 2360 | 2360 |
| Short Name | text: 2360 | 2360 |
| Employee Type | text: 2360 | 2 |
| Internal KLx | blank: 1885, text: 475 | 475 |
| External KLx | blank: 475, text: 1885 | 1885 |
| Organization | text: 2360 | 2 |
| Business Unit | blank: 927, text: 1433 | 15 |
| Other BU | blank: 52, text: 2308 | 109 |
| Team | blank: 1015, text: 1345 | 253 |
| Other Team | blank: 148, text: 2212 | 511 |
| Email | blank: 2360 | 0 |
| Email K Lx | text: 2360 | 2360 |
| Client Email | blank: 2360 | 0 |
| Profile | text: 2360 | 108 |
| Seniority | text: 2360 | 3 |
| Entry Date | blank: 11, datetime: 2349 | 728 |
| Internalization Date | blank: 1885, datetime: 475 | 289 |
| Leave Date | blank: 1295, datetime: 1065 | 690 |
| Windows | blank: 2360 | 0 |
| Role | blank: 124, text: 2236 | 14 |
| Manager | blank: 1302, text: 1058 | 80 |
| Manager Email | blank: 1302, text: 1058 | 80 |
| French Speaker | blank: 509, text: 1851 | 7 |
| English Speaker | blank: 301, text: 2059 | 7 |
| Portuguese Speaker | blank: 1361, text: 999 | 7 |
| Date Of Birth | datetime: 2360 | 25 |
| Gender | text: 2360 | 2 |
| Nationality | blank: 2360 | 0 |
| Hard Skills | blank: 2360 | 0 |
| Soft Skills | blank: 2360 | 0 |
| Job Title | blank: 981, text: 1379 | 63 |
| Commentary | blank: 2360 | 0 |
| Is Active | bool: 2360 | 2 |
| Is Invited | bool: 2360 | 2 |
- Format example for `Entry Date` is `2020-01-01 12:00:00`.
- Format example for `Internalization Date` is `2022-11-13 12:00:00`.
- Format example for `Leave Date` is `2022-02-11 12:00:00`.
- Format example for `Date Of Birth` is `1976-01-01 12:00:00`.

## LinkedIn_LearnerDetail_30Sep2026-31Oct2026.csv

SHA-256 `b518d81487d84ef6dc83322f3aa9617b6692a4dc3dadfa3028744c7ae3f8ef32`.
UTF-8 BOM, delimiter `,`. Row widths {19: 603}.

### CSV

603 rows, 19 columns.

| Header | Observed types and counts | Distinct nonblank |
|---|---|---:|
| Name | text: 603 | 87 |
| Email | text: 603 | 87 |
| Unique User ID | text: 603 | 87 |
| Content Name | text: 603 | 285 |
| Content Provider | text: 603 | 2 |
| Content Type | text: 603 | 4 |
| Content ID | integer text: 550, text: 53 | 286 |
| Hours Viewed (LinkedIn Learning and Organization Content Only) | blank: 262, clock: 341 | 267 |
| Percent Completed | text: 603 | 45 |
| Started (PST/PDT) | text: 603 | 527 |
| Last Viewed During Time Range (PST/PDT) | text: 603 | 505 |
| Completed At (PST/PDT) | blank: 172, text: 431 | 362 |
| Total Assessments | blank: 262, integer text: 341 | 14 |
| Number of Assessments Completed | blank: 262, integer text: 341 | 12 |
| Skills | text: 603 | 171 |
| Course Name (LinkedIn Videos Only) | blank: 603 | 0 |
| Course ID (LinkedIn Videos Only) | blank: 603 | 0 |
| Groups (At Time Of Engagement) | text: 603 | 18 |
| Groups (Current Membership) | text: 603 | 18 |
- Format example for `Hours Viewed (LinkedIn Learning and Organization Content Only)` is `01:04:47`.
- Format example for `Started (PST/PDT)` is `10/23/26, 8:18 AM`.
- Format example for `Last Viewed During Time Range (PST/PDT)` is `10/23/26, 8:18 AM`.
- Format example for `Completed At (PST/PDT)` is `10/23/26, 8:18 AM`.

## Pluralsight_CourseSummary_202610.csv

SHA-256 `d5f65aec92d107b227b67745c2347121ac34c1a5317d4dad19d6ff24b644f5c7`.
UTF-8 BOM, delimiter `,`. Row widths {19: 67}.

### CSV

67 rows, 19 columns.

| Header | Observed types and counts | Distinct nonblank |
|---|---|---:|
| AccountName | text: 67 | 1 |
| TeamName | blank: 5, text: 62 | 7 |
| FirstName | text: 67 | 20 |
| LastName | text: 67 | 18 |
| Email | text: 67 | 23 |
| Note | blank: 67 | 0 |
| StartDate | ISO date: 67 | 14 |
| ContentType | text: 67 | 1 |
| ContentId | text: 67 | 57 |
| ContentName | text: 67 | 57 |
| ContentDuration | decimal text: 67 | 57 |
| LastViewDate | ISO date: 67 | 18 |
| Year | integer text: 67 | 1 |
| Month | integer text: 67 | 1 |
| TotalHours | decimal text: 67 | 67 |
| CompletionPercentage | decimal text: 13, integer text: 54 | 14 |
| Subjects | text: 67 | 56 |
| UserType | text: 67 | 2 |
| RoleType | text: 67 | 2 |
- Format example for `StartDate` is `2026-06-01`.
- Format example for `ContentDuration` is `0.90878703`.
- Format example for `LastViewDate` is `2026-10-01`.
- Format example for `TotalHours` is `0.09777778`.
- Format example for `CompletionPercentage` is `1`.

## Referencial_IFCAM_Structure_2026.xlsx

SHA-256 `699483d4aebc4256395c35ae644a78630a7d7205fdef40165aed0bd009c34046`.

### Sheet1

19 rows, 2 columns.

| Header | Observed types and counts | Distinct nonblank |
|---|---|---:|
| BU KLx 360 | text: 19 | 19 |
| Structure Name | text: 19 | 19 |

## generic_KLx_AC_PIFOR_20261106.csv

SHA-256 `d89687c389297810a3482234904e6b8569719379e13ead57df1740fff3986d71`.
UTF-8 BOM, delimiter `;`. Row widths {27: 1155}.

### CSV

1155 rows, 27 columns.

| Header | Observed types and counts | Distinct nonblank |
|---|---|---:|
| ExternalID | text: 1155 | 1155 |
| Login | text: 1155 | 1155 |
| LastName | text: 1155 | 63 |
| FirstName | text: 1155 | 57 |
| Email | text: 1155 | 1155 |
| Import_DomainExternalId | integer text: 1155 | 1 |
| Structures.Structure.ExternalId | text: 1155 | 15 |
| Import_CodeProfils | text: 1155 | 2 |
| Prefix | integer text: 1155 | 2 |
| PositionTitle | text: 1155 | 4 |
| JobStartedOn | slash date: 1155 | 401 |
| Category | text: 1155 | 2 |
| ManagerExternalId | text: 1155 | 23 |
| Code | text: 1155 | 1155 |
| PasswordClear! | blank: 1155 | 0 |
| Gender | integer text: 1155 | 2 |
| BornOn | slash date: 1155 | 25 |
| DomainStartedOn | blank: 1155 | 0 |
| StartedOn | blank: 1155 | 0 |
| FinishedOn | blank: 1155 | 0 |
| Language! | integer text: 1155 | 2 |
| OptionalField1 | blank: 1155 | 0 |
| OptionalField2 | blank: 1155 | 0 |
| OptionalField3 | blank: 1155 | 0 |
| OptionalField4# | text: 1155 | 12 |
| OptionalEnumField42 | blank: 1, integer text: 1154 | 1 |
| (empty) | blank: 1155 | 0 |

## Certifications.csv

SHA-256 `1818a86bd6a6737c62ca333ae542db83db4d6976c34b3c57c94fb188c16fad13`.
UTF-8 BOM, delimiter `,`. Row widths {11: 60}.

### CSV

60 rows, 11 columns.

| Header | Observed types and counts | Distinct nonblank |
|---|---|---:|
| CertificationID | text: 60 | 60 |
| EmployeeEmail | text: 60 | 60 |
| Name | text: 60 | 1 |
| Issuer | text: 60 | 1 |
| ObtainedDate | ISO date: 60 | 1 |
| ExpirationDate | ISO date: 60 | 3 |
| RoleRelevant | boolean: 60 | 2 |
| ValidationState | text: 60 | 2 |
| EvidenceReference | text: 60 | 60 |
| CostEUR | integer text: 60 | 1 |
| Provenance | text: 60 | 1 |
- Format example for `ObtainedDate` is `2026-01-10`.
- Format example for `ExpirationDate` is `2026-12-01`.

## Employee_Contract_History.csv

SHA-256 `ab07a0fd49cb648dc726e4c93858f320c492a49362e494398eb5b269908cc42d`.
UTF-8 BOM, delimiter `,`. Row widths {36: 321}.

### CSV

321 rows, 36 columns.

| Header | Observed types and counts | Distinct nonblank |
|---|---|---:|
| PersonReference | text: 321 | 287 |
| SourceRow | integer text: 321 | 321 |
| Full Name | text: 321 | 287 |
| Short Name | text: 321 | 287 |
| Employee Type | text: 321 | 2 |
| Internal KLx | blank: 311, text: 10 | 10 |
| External KLx | blank: 10, text: 311 | 281 |
| Organization | text: 321 | 2 |
| Business Unit | blank: 316, text: 5 | 4 |
| Other BU | blank: 17, text: 304 | 22 |
| Team | blank: 316, text: 5 | 5 |
| Other Team | blank: 31, text: 290 | 118 |
| Email | blank: 321 | 0 |
| Email K Lx | text: 321 | 287 |
| Client Email | blank: 321 | 0 |
| Profile | text: 321 | 33 |
| Seniority | text: 321 | 3 |
| Entry Date | blank: 6, text: 315 | 195 |
| Internalization Date | blank: 313, text: 8 | 8 |
| Leave Date | blank: 2, text: 319 | 240 |
| Windows | blank: 321 | 0 |
| Role | text: 321 | 2 |
| Manager | blank: 183, text: 138 | 21 |
| Manager Email | blank: 183, text: 138 | 21 |
| French Speaker | blank: 149, text: 172 | 6 |
| English Speaker | blank: 86, text: 235 | 6 |
| Portuguese Speaker | blank: 289, text: 32 | 4 |
| Date Of Birth | text: 321 | 25 |
| Gender | text: 321 | 2 |
| Nationality | blank: 321 | 0 |
| Hard Skills | blank: 321 | 0 |
| Soft Skills | blank: 321 | 0 |
| Job Title | blank: 311, text: 10 | 7 |
| Commentary | blank: 321 | 0 |
| Is Active | boolean: 321 | 1 |
| Is Invited | boolean: 321 | 1 |
- Format example for `Entry Date` is `2019-12-03 00:00:00`.
- Format example for `Internalization Date` is `2021-03-01 00:00:00`.
- Format example for `Leave Date` is `2022-11-12 00:00:00`.
- Format example for `Date Of Birth` is `1977-01-01 00:00:00`.

## Employee_Movements.csv

SHA-256 `da5b7be292500cec70cc855b86238f4f1a626d1f9760aa6ce4706d2cea61b7b9`.
UTF-8 BOM, delimiter `,`. Row widths {8: 9}.

### CSV

9 rows, 8 columns.

| Header | Observed types and counts | Distinct nonblank |
|---|---|---:|
| MovementID | text: 9 | 9 |
| Scenario | text: 9 | 9 |
| EffectiveDate | ISO date: 9 | 1 |
| EmployeeEmailBefore | blank: 1, text: 8 | 8 |
| EmployeeExternalIDBefore | blank: 1, text: 8 | 8 |
| BeforeJSON | JSON object text: 9 | 8 |
| AfterJSON | JSON object text: 9 | 9 |
| Provenance | text: 9 | 1 |
- Format example for `EffectiveDate` is `2026-12-02`.

## Learning_Path_Assignments.csv

SHA-256 `da85d4c833a51b8cfb744b1c41c18143d0d96dbd35161c75921737049b722c87`.
UTF-8 BOM, delimiter `,`. Row widths {6: 30}.

### CSV

30 rows, 6 columns.

| Header | Observed types and counts | Distinct nonblank |
|---|---|---:|
| PathAssignmentID | text: 30 | 30 |
| EmployeeEmail | text: 30 | 30 |
| PathID | text: 30 | 1 |
| AssignedDate | ISO date: 30 | 1 |
| TargetDate | ISO date: 30 | 1 |
| Provenance | text: 30 | 1 |
- Format example for `AssignedDate` is `2026-11-20`.
- Format example for `TargetDate` is `2026-12-20`.

## Learning_Paths.csv

SHA-256 `0ee27937b2e18321bcd1001f7b87f78a0edad4d22e96788730a99564dc443124`.
UTF-8 BOM, delimiter `,`. Row widths {6: 5}.

### CSV

5 rows, 6 columns.

| Header | Observed types and counts | Distinct nonblank |
|---|---|---:|
| PathID | text: 5 | 1 |
| PathName | text: 5 | 1 |
| ModuleID | text: 5 | 5 |
| CourseID | text: 5 | 5 |
| Mandatory | boolean: 5 | 1 |
| Sequence | integer text: 5 | 5 |

## PIFOR_Course_Mapping.csv

SHA-256 `c20881140b296d0a7504a69d16a1c3dccc2da7acbeb92581cbb6c47f854cee00`.
UTF-8 BOM, delimiter `,`. Row widths {5: 13}.

### CSV

13 rows, 5 columns.

| Header | Observed types and counts | Distinct nonblank |
|---|---|---:|
| PIFORCode | text: 13 | 13 |
| CourseID | text: 13 | 13 |
| ProviderContentID | text: 13 | 13 |
| InitialDeadlineDays | integer text: 13 | 1 |
| Provenance | text: 13 | 1 |

## Platform_Access.csv

SHA-256 `1e79476408a12d5affbd8cd31767d268da6d22414696df4c4edd2414d9e44e8c`.
UTF-8 BOM, delimiter `,`. Row widths {6: 100}.

### CSV

100 rows, 6 columns.

| Header | Observed types and counts | Distinct nonblank |
|---|---|---:|
| AccessID | text: 100 | 100 |
| EmployeeEmail | text: 100 | 100 |
| Provider | text: 100 | 3 |
| State | text: 100 | 2 |
| RenewalDate | ISO date: 75, blank: 25 | 1 |
| Provenance | text: 100 | 1 |
- Format example for `RenewalDate` is `2027-01-31`.

## Supplementary_Learning_Activity.csv

SHA-256 `864bce042b9ec911e6d87e4200bcdc9779c148480efa9fa06fb34c907383e58d`.
UTF-8 BOM, delimiter `,`. Row widths {11: 190}.

### CSV

190 rows, 11 columns.

| Header | Observed types and counts | Distinct nonblank |
|---|---|---:|
| ActivityID | text: 190 | 190 |
| EmployeeEmail | text: 190 | 58 |
| Provider | text: 190 | 2 |
| ProviderContentID | integer text: 170, text: 20 | 43 |
| CourseID | text: 190 | 43 |
| ProgressPercent | integer text: 190 | 3 |
| CompletionDate | ISO date: 66, blank: 124 | 1 |
| ActivityDate | ISO date: 190 | 2 |
| Hours | decimal text: 66, integer text: 124 | 3 |
| Provenance | text: 190 | 2 |
| RequestID | blank: 150, text: 40 | 40 |
- Format example for `CompletionDate` is `2026-11-25`.
- Format example for `ActivityDate` is `2026-11-25`.
- Format example for `Hours` is `0.5`.

## Training_Approvals.csv

SHA-256 `7b23e09fbfa36c00e1164d121d14ba1f75c18edb5782ebb97e22eff610fac1fc`.
UTF-8 BOM, delimiter `,`. Row widths {7: 160}.

### CSV

160 rows, 7 columns.

| Header | Observed types and counts | Distinct nonblank |
|---|---|---:|
| ApprovalID | text: 160 | 160 |
| RequestID | text: 160 | 80 |
| Sequence | integer text: 160 | 3 |
| Role | text: 160 | 3 |
| Decision | text: 160 | 2 |
| DecisionDate | ISO date: 160 | 3 |
| Provenance | text: 160 | 1 |
- Format example for `DecisionDate` is `2026-11-21`.

## Training_Assignments.csv

SHA-256 `21d268d13533ec69f9b96665d570b79fe31d462efa9bb5d61f6d92b2539299bd`.
UTF-8 BOM, delimiter `,`. Row widths {7: 300}.

### CSV

300 rows, 7 columns.

| Header | Observed types and counts | Distinct nonblank |
|---|---|---:|
| AssignmentID | text: 300 | 300 |
| EmployeeEmail | text: 300 | 120 |
| CourseID | text: 300 | 300 |
| Type | text: 300 | 3 |
| AssignedDate | ISO date: 300 | 1 |
| TargetDate | ISO date: 100, blank: 200 | 3 |
| Provenance | text: 300 | 1 |
- Format example for `AssignedDate` is `2026-11-20`.
- Format example for `TargetDate` is `2026-12-01`.

## Training_Catalogue.csv

SHA-256 `fb02b56d45d165f74c462ead7c1e67e97aa9e6fe0a11ecb1a88e7d36aaca20c5`.
UTF-8 BOM, delimiter `,`. Row widths {10: 385}.

### CSV

385 rows, 10 columns.

| Header | Observed types and counts | Distinct nonblank |
|---|---|---:|
| CourseID | text: 385 | 385 |
| Provider | text: 385 | 3 |
| ProviderContentID | integer text: 265, text: 120 | 385 |
| Title | text: 385 | 384 |
| Category | text: 385 | 2 |
| DurationHours | blank: 286, decimal text: 99 | 74 |
| CostEUR | integer text: 385 | 1 |
| Active | boolean: 385 | 1 |
| ExternalURL | text: 385 | 385 |
| URLProvenance | text: 385 | 1 |
- Format example for `DurationHours` is `0.4166666666666667`.

## Training_Requests.csv

SHA-256 `36832e9332161bae87e114debe62c553dddb67e2c397b0215d91204869474eaa`.
UTF-8 BOM, delimiter `,`. Row widths {9: 100}.

### CSV

100 rows, 9 columns.

| Header | Observed types and counts | Distinct nonblank |
|---|---|---:|
| RequestID | text: 100 | 100 |
| EmployeeEmail | text: 100 | 100 |
| CourseID | text: 100 | 100 |
| RequestDate | ISO date: 100 | 1 |
| CostEUR | integer text: 100 | 2 |
| Currency | text: 100 | 1 |
| State | text: 100 | 3 |
| Justification | text: 100 | 1 |
| Provenance | text: 100 | 1 |
- Format example for `RequestDate` is `2026-11-20`.
