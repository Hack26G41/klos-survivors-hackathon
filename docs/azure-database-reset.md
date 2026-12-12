# Resetting the Azure database to the baseline

The design document (section 4.1) asks for the clean baseline to be restored before the final comparison with the organiser's private outputs. Normal Azure deploys keep the database as it is, so everything tried during testing and demos stays there until someone resets it.

## How to reset

1. On GitHub, open **Actions → Learning Hub CI and Azure deployment → Run workflow**.
2. Pick the branch to deploy (normally `main`), tick **Reset the Azure database to the organiser's baseline**, and run it.
3. The run tests the code, resets the database, then deploys as usual. Push-triggered deploys and manual runs without the box ticked never touch the data.

Command line equivalent: `gh workflow run ci-cd.yml --ref main -f reset_database=true`.

## What the reset does

[`reset-baseline.sh`](../infrastructure/azure/reset-baseline.sh) runs on the VM before [`deploy.sh`](../infrastructure/azure/deploy.sh):

1. Restores the clean baseline backup (`baseline.dump`, see below) into a separate database, `klx_baseline`. Until one is staged it falls back to the VM's first backup (`initial.dump`), which does not pass the check below: it was taken after the app had been used.
2. Checks it against [`baseline-expected.txt`](../infrastructure/azure/baseline-expected.txt): the row count of every table, requests by state and stage, and assignments by type and state, taken from a fresh load of the organiser's files. It contains counts only, no personal data. Any request, approval, enrolment, onboarding, career path, course draft, notification or assistant action changes a count. If the backup does not match, the job stops and prints the differences. The live database and the running app are not touched.
3. Saves a private copy of the live database in `~/klx-learning-hub/backups` on the VM (the last 3 are kept).
4. Stops the app and replaces the live database with `klx_baseline`. `deploy.sh` then starts the app, and its migrations bring the schema up to date.

Tables whose size depends on the app version or on start-ups (migration history, audit and import logs, the compliance cache, sessions) are not compared.

## The clean baseline backup on the VM

`baseline.dump` is a fresh load of the organiser's files. It reaches the VM the same way as the first backup: encrypted to the VM's own transfer key, so only that VM can read it.

1. While none is staged, every deploy prints the VM's public key in the "Configure the VM" step.
2. Load the organiser's files into an empty database, check `baseline-fingerprint.sql` against `baseline-expected.txt`, and dump it (`pg_dump -Fc --no-owner --no-acl --exclude-table-data=public.user_session`).
3. `infrastructure/azure/encrypt-baseline.sh baseline.dump vm-public.pem out/` writes the two files to send.
4. Attach them to a release tagged `azure-db-baseline`. The next deploy decrypts and stages the backup ([`stage-baseline.sh`](../infrastructure/azure/stage-baseline.sh)); then delete the release. The backup stays on the VM for later resets.

## What a reset keeps and removes

It keeps all features and their rules (career framework, onboarding course list, skills map), which live in the code. Figures such as newcomers, seniority mix and skill gaps are recalculated from the HR data on every start.

It removes everything users did since the baseline: requests, approvals, enrolments, career paths that were started, onboarding assignments, AI course drafts (including published ones), reminders, notifications and assistant history.

## Refreshing the expected fingerprint

Only needed if the organiser's files or the importer change. Load the files into an empty database (`scripts/dev-db.sh`, then start the backend with `KLX_DATA_DIR` pointing at the participant folder), and run:

```bash
psql -Atf infrastructure/azure/baseline-fingerprint.sql   # replace the data lines of baseline-expected.txt with the output
```

## Resetting a local Docker Compose stack

```bash
docker compose down -v && docker compose up -d --build
```

`-v` deletes the local database volume. On the next start the backend loads the organiser's files from `KLX_DATA_HOST_DIR` again.
