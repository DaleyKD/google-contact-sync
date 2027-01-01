# Notes for coding agents

[README.md](README.md) covers building and testing, and [DESIGN.md](DESIGN.md) covers how the app works.

- **Branch names** start with the kind of work: `feat/`, `fix/`, `chore/` and so on.
- **Gradle on Windows:** set `JAVA_HOME` to Android Studio's `jbr` folder if Java isn't installed
  separately. If a build fails with "Unable to establish loopback connection", set `JAVA_TOOL_OPTIONS` to
  `-Djdk.net.unixdomain.tmpdir=<short folder>`; the repo's own `build` folder has worked.
