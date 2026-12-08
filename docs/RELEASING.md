# Releasing to Maven Central

This project uses the official Sonatype **Central Publishing Maven Plugin** (`central-publishing-maven-plugin`) configured under the `central-release` profile in `pom.xml`, plus an automated GitHub Actions workflow in `.github/workflows/release.yml`.

## One-Time Setup

### 1. Register Namespace on Sonatype Central Portal
1. Sign in to [https://central.sonatype.com/](https://central.sonatype.com/) using your GitHub account (`vemo-chen`).
2. Your `io.github.vemo-chen` namespace is automatically verified when signed in with GitHub (or follow the portal's one-click GitHub verification).
3. Go to **Account → Generate User Token** and save the generated **Username** and **Password**.

### 2. Generate & Publish a GPG Key
```bash
# Generate a new RSA 4096 key (remember the passphrase)
gpg --full-generate-key

# List keys and copy the long KEY_ID
gpg --list-secret-keys --keyid-format=long

# Publish your public key to a keyserver checked by Sonatype
gpg --keyserver keyserver.ubuntu.com --send-keys <KEY_ID>

# Export ASCII-armored private key for GitHub Actions secret
gpg --armor --export-secret-keys <KEY_ID>
```

### 3. Add GitHub Repository Secrets
In `vemo-chen/nginx-java-crossplane` → **Settings → Secrets and variables → Actions**, add:

| Secret Name | Value |
| :--- | :--- |
| `MAVEN_CENTRAL_USERNAME` | Sonatype Central Portal User Token username |
| `MAVEN_CENTRAL_PASSWORD` | Sonatype Central Portal User Token password |
| `GPG_PRIVATE_KEY` | Output of `gpg --armor --export-secret-keys <KEY_ID>` |
| `GPG_PASSPHRASE` | Passphrase for the GPG key |

---

## Publishing a New Release

1. Update `<version>` in `pom.xml` from `0.1.0-SNAPSHOT` to `0.1.0` (and update version in `README.md`), commit, and push to `main`.
2. Create and publish a GitHub Release tagged `v0.1.0` (via UI or `gh release create v0.1.0 --generate-notes`).
3. GitHub Actions automatically runs `mvn -B clean deploy -Pcentral-release`, signs all artifacts (JAR, sources, javadoc, POM), uploads to Sonatype Central Portal, and publishes to Maven Central.
4. Bump `<version>` in `pom.xml` to the next development snapshot (e.g. `0.2.0-SNAPSHOT`).

## Local Release (Optional)

Add the `central` server to `~/.m2/settings.xml`:

```xml
<servers>
    <server>
        <id>central</id>
        <username>YOUR_TOKEN_USERNAME</username>
        <password>YOUR_TOKEN_PASSWORD</password>
    </server>
</servers>
```

Then run:

```bash
mvn clean deploy -Pcentral-release
```

## Deploying to a Private Company Nexus (Without Modifying `pom.xml`)

Because `central-publishing-maven-plugin` is scoped to the `central-release` profile, deploying to an internal Nexus remains clean:

```bash
mvn clean deploy -DskipTests \
  -DaltDeploymentRepository=<server-id>::https://your-nexus.example.com/repository/maven-releases/
```
