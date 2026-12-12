# Learning Hub on the Azure VM

The [GitHub Actions workflow](../../.github/workflows/ci-cd.yml) tests the Java 21 backend, builds Angular and smoke-tests the complete Compose stack. Pushes to `main` and the current delivery branch `feat/improved-ai-assistant` bundle the tested Docker images into a private, immutable Actions artifact. The `klx-azure` runner on `hack26-g4-vs02` loads and deploys those images after checking the archive hash. Pull request jobs run on GitHub-hosted runners.

## Prepare the VM once

1. Connect as the VM administrator through Azure Bastion. On Ubuntu x64 install Docker Engine and the Compose v2 plugin, version 2.24.4 or newer. Confirm that the dedicated runner account can execute `docker info` and that the VM can reach GitHub and Docker Hub. [Docker for Ubuntu](https://docs.docker.com/engine/install/ubuntu/)
2. As the runner account, run [init-config.sh](../../infrastructure/azure/init-config.sh) on the VM. It creates `~/klx-learning-hub/.env` with a fresh database password and signing secret. Set `OPENAI_API_KEY` in that private VM file to enable the same GPT-6.2 Sol integration.
3. If migrating an existing local database, run the following from the project directory on the source machine and copy the resulting archive directly to the VM over SSH. For a VM reachable only through Bastion, open a native-client Bastion tunnel to its SSH port first. Verify the VM's SSH host key before the transfer. [Azure Bastion native client](https://learn.microsoft.com/azure/bastion/connect-native-client-windows)

   ```sh
   bash infrastructure/azure/backup-local.sh /private/path/initial.dump
   scp -P 22022 /private/path/initial.dump azureuser@127.0.0.1:klx-learning-hub/initial.dump
   ```

   Use the local SSH port of your tunnel in place of `22022`. The archive contains participant records and account data. Keep it private on both machines. The app restores it in one transaction on the first deploy if PostgreSQL is empty. The backup omits local browser sessions, so users sign in again.
4. In the private repository, open **Settings → Actions → Runners → New self-hosted runner** and follow GitHub's Linux x64 instructions on the VM. Register the runner as `hack26-g4-vs02` with the extra label `klx-azure`. Install and start it as a service after the VM configuration and database archive are ready. [Register a self-hosted runner](https://docs.github.com/actions/how-tos/manage-runners/self-hosted-runners/add-runners) · [Run it as a service](https://docs.github.com/actions/how-tos/manage-runners/self-hosted-runners/configure-the-application)

## Verify the release

The deployment checks the frontend, backend health, and Flyway migrations. PostgreSQL uses a named Docker volume. The frontend binds to `0.0.0.0:4200` on the VM so it can be reached through an Azure public IP, while the backend and PostgreSQL remain on the Compose network. The workflow preserves the database volume on redeploy and tries the last healthy application images if a release fails its health checks. The application image artifact expires after 30 days, so register the VM runner before then.

If the VM has no public IP or port 4200 is blocked by its network security group, use an SSH tunnel as a private fallback. For a tunnel opened to SSH on local port `22022`, forward the frontend from the VM before opening `http://127.0.0.1:4200` in a browser.

```sh
ssh -N -p 22022 -L 127.0.0.1:4200:127.0.0.1:4200 azureuser@127.0.0.1
```
