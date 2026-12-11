# Technology compatibility matrix

Version pins identify the proposed specification baseline. Registry and vendor-document checks establish availability or supported version families as indicated. Project builds, transitive dependency resolution and target-platform image tests are implementation evidence.

| Component | Exact selected version or pinning gate | Evidence |
|---|---|---|
| Angular framework, Router, Reactive Forms, HTTP | 22.3.3 | npm `latest` registry returned 22.3.3. [Angular releases](https://github.com/angular/angular/releases/tag/v22.3.3) |
| Angular CLI and build tooling | 22.3.1 | npm latest registry verified the independent CLI patch and Node engine range. [Angular CLI](https://github.com/angular/angular-cli/releases) |

| Angular Material and CDK | 22.3.3 | Registry verified both and verified Material accepts Angular 22 and RxJS 7.8.2. [Material releases](https://github.com/angular/components/releases/tag/v22.3.3) |
| Node | 26.13.0 | Observed local runtime and supported major for Angular 22. [Angular version compatibility](https://angular.dev/reference/versions) |
| TypeScript and RxJS | 6.0.3 and 7.8.2 | Registry release existence verified, both in Angular 22 supported ranges. [Angular version compatibility](https://angular.dev/reference/versions) |
| Tailwind CSS, Chart.js, Playwright | 4.3.0, 4.5.1, 1.58.2 | Registry release existence verified. Build, layout and browser integration remain pending. [Tailwind](https://tailwindcss.com/docs/installation), [Chart.js](https://www.chartjs.org/docs/latest/), [Playwright](https://playwright.dev/docs/intro) |
| Java | 17, compile release 17 | Required Java major and minimum in both selected Spring lines. Pin the runtime image patch and digest at bootstrap. [Boot requirements](https://docs.spring.io/spring-boot/3.5/system-requirements.html) |
| Spring Boot Web MVC, JPA, Security, Validation, Actuator | Boot 3.5.16 and its BOM | Stable and Java 17 per vendor docs. Spring AI 1.1.8 upstream builds against Boot 3.5.15 in the same 3.5 line. Verify the proposed patch combination with clean startup and dependency tree. [Boot requirements](https://docs.spring.io/spring-boot/3.5/system-requirements.html), [Spring AI release POM](https://github.com/spring-projects/spring-ai/blob/v1.1.8/pom.xml) |
| Spring AI, ChatClient, Ollama, pgvector, RAG and MCP | 1.1.8 through `spring-ai-bom` | Stable, Java 17 upstream POM, Spring Boot 3.5 family. Transport properties documented on selected release. [Spring AI 1.1 docs](https://docs.spring.io/spring-ai/reference/1.1/index.html) |
| Maven and Wrapper | Maven 3.9.11, Wrapper distribution checksum to pin | Published Maven release. Current scaffold Wrapper points to 3.10.3 and should be aligned at bootstrap. [Maven 3.9.11](https://maven.apache.org/docs/3.9.11/release-notes.html) |
| PostgreSQL JDBC, Flyway | 42.7.11 and 11.7.2 | Boot BOM metadata verified. Add Flyway PostgreSQL database module at managed version. [Boot coordinates](https://docs.spring.io/spring-boot/3.5/appendix/dependency-versions/coordinates.html) |
| JUnit, Mockito, Testcontainers | 5.12.2, 5.17.0, 1.21.4 | Boot BOM metadata verified. [Boot coordinates](https://docs.spring.io/spring-boot/3.5/appendix/dependency-versions/coordinates.html) |
| springdoc OpenAPI / Swagger UI | 2.8.16 | Published stable release proposed for the selected Boot 3.5 line. Resolve and verify runtime bean compatibility in bootstrap. [springdoc release](https://github.com/springdoc/springdoc-openapi/releases/tag/v2.8.16) |
| Commons CSV and Apache POI for XLSX and DOCX text | 1.14.1 and 5.4.1 | Proposed stable pins. Use `poi-ooxml` (XSSF/XWPF). Verify resolved dependencies and security scan before deployment. [Commons CSV](https://commons.apache.org/proper/commons-csv/), [Apache POI](https://poi.apache.org/) |
| PostgreSQL / pgvector | `pgvector/pgvector:0.8.2-pg17` | Proposed image tag. Record registry digest and actual PostgreSQL patch from the selected image, then verify extension version. [pgvector](https://github.com/pgvector/pgvector/tree/v0.8.2) |
| Ollama | 0.40.16 local CLI observed | Container artifact and target server version require independent verification. [Ollama releases](https://github.com/ollama/ollama/releases) |
| Local models | `qwen3:14b`, `nomic-embed-text` | Both observed in local model inventory. See validation report for behavior and embedding evidence. [Qwen3](https://ollama.com/library/qwen3:14b), [Nomic Embed Text](https://ollama.com/library/nomic-embed-text) |
| Azure Ubuntu | 24.04 LTS | Proposed host release. Region, image version, VM SKU and sizing require deployment validation. [Azure Ubuntu VM](https://learn.microsoft.com/en-us/azure/virtual-machines/linux/quick-create-portal) |
| Docker Engine / Compose v2 | 28.5.2 / 2.40.3 proposed | Confirm packages for Ubuntu 24.04, update to supported secure patches before deployment and record versions. [Docker](https://docs.docker.com/engine/install/ubuntu/), [Compose releases](https://github.com/docker/compose/releases) |
| Nginx / optional k3s | 1.28.2 / v1.34.3+k3s1 proposed | Verify stable registry/installer artifacts and target architecture. Record immutable deployment pins. [Nginx tags](https://github.com/nginx/nginx/tags), [k3s releases](https://github.com/k3s-io/k3s/releases) |
| GitHub Actions | Pin checked action SHAs before workflow use | Release platform is hosted. Record resolved immutable refs at implementation. [GitHub Actions security](https://docs.github.com/en/actions/security-for-github-actions/security-guides/security-hardening-for-github-actions) |
| OpenSpec | 2.0.0 | Executed official Node CLI, schema `spec-driven`. [CLI reference](https://github.com/Fission-AI/OpenSpec/blob/main/docs/cli.md) |

The existing scaffold reports Boot 4.2.0 with Spring AI 2.1.0 and Java 17. The chosen Spring 3.5/AI 1.1 pairing has vendor evidence for the Java baseline and the required MCP transport. The implementation bootstrap will record concrete lockfiles and reject prerelease/SNAPSHOT dependencies. An exact OCI digest or platform-patch result cannot be inferred from compatibility documentation alone.
