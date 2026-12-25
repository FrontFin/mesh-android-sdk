---
name: bump-version
description: >
  Bumps the mesh-android-sdk version using semantic versioning, then writes short,
  human-readable release notes in CHANGELOG.md. Use this skill whenever the user asks to
  bump the version, release a new version, update the version number, prepare a release,
  or update the changelog. Also trigger when the user says things like "we're ready to
  release" or "what version should this be?".

  Steps: diff HEAD against the latest git tag → classify changes as MAJOR/MINOR/PATCH →
  increment the `mesh-link` version in gradle/libs.versions.toml → write the release
  notes in CHANGELOG.md.
---

## bump-version skill

### Step 1 — Sync with remote, find the latest tag, and build the diff

First, fetch the latest commits and all tags from origin so the diff reflects the true
published state rather than a stale local snapshot:

```bash
git fetch origin main --tags
```

Then find the latest tag:

```bash
git describe --tags --abbrev=0
```

If no tags exist, treat the full history as the diff (use `git log --oneline` for context) and
assume the current version in `gradle/libs.versions.toml` is the starting point.

```bash
git diff <latest-tag>..HEAD --stat
git diff <latest-tag>..HEAD -- \
  'link/src/main/java/com/meshconnect/link/entity/' \
  'link/src/main/java/com/meshconnect/link/ui/LaunchLink.kt' \
  'link/src/main/java/com/meshconnect/link/ui/LinkActivity.kt' \
  'link/src/main/java/com/meshconnect/link/ui/LinkViewModel.kt' \
  'link/src/main/java/com/meshconnect/link/utils/' \
  'link/proguard-rules.pro'
```

Also capture the commit log for the changelog summary:

```bash
git log <latest-tag>..HEAD --oneline
```

---

### Step 2 — Classify the bump

Analyse the diff output against these rules (apply the highest matching level):

#### MAJOR — any of:
- A public class, interface, or `data class` in `entity/` is **deleted or renamed**
- A field is **removed** from a public `data class` (e.g. `LinkConfiguration`, `LinkPayload` subtypes,
  `AccountToken`, `IntegrationAccessToken`)
- A method signature in `LaunchLink.kt` or `JSBridge.kt` is changed in a breaking way
- `proguard-rules.pro` removes a `-keep` rule for a previously public class

#### MINOR — any of (and no MAJOR):
- A **new field** is added to `LinkConfiguration`, `LinkPayload`, or another public `data class`
- A **new sealed subtype** is added to `LinkPayload` or `LinkResult`
- A **new public utility file** is added under `utils/`
- A **new enum value** is added to any public enum (e.g. `LinkTheme`)
- `LaunchLink.kt` gains new optional parameters

#### PATCH — everything else:
- Bug fixes, internal refactors, test additions or changes
- README, CHANGELOG, or `CLAUDE.md` edits
- Dependency version bumps that don't affect the public API
- New or changed private/internal functions
- Changes confined to `usecase/`, `converter/`, or the `app/` demo module

When in doubt between MINOR and PATCH, prefer MINOR. When in doubt between MAJOR and MINOR,
**ask the user** before proceeding — a wrong MAJOR bump is hard to undo after publishing.

---

### Step 3 — Read and bump the version

Read the current version:

```bash
grep 'mesh-link' gradle/libs.versions.toml
```

The line looks like:
```
mesh-link = "3.2.0"
```

Apply the bump:
- **MAJOR**: increment first number, reset others to 0  →  `3.2.0` → `4.0.0`
- **MINOR**: increment second number, reset third to 0  →  `3.2.0` → `3.3.0`
- **PATCH**: increment third number                     →  `3.2.0` → `3.2.1`

Write the new version back using Edit — change only the `mesh-link` line, nothing else.

---

### Step 4 — Write the release notes in CHANGELOG.md

Follow [Keep a Changelog 1.1.0](https://keepachangelog.com/en/1.1.0/) for the sections
and the writing, with one house rule: the heading is the bare version, `## X.Y.Z`. This
section **is** the release notes: `release.yml` copies it into the GitHub release, so
write it for an app developer deciding whether and how to upgrade, not as a commit log.

PRs may add their notes under a `## Unreleased` section at the top of the file, so first
check for one:

```bash
grep -n '^## ' CHANGELOG.md | head -3
```

- **`## Unreleased` exists** — rename that heading to `## X.Y.Z`. Keep its entries, add a
  bullet for each consumer-visible change in the commit log that is not there yet, and
  rewrite or drop any bullet that breaks the writing rules below. Do **not** prepend a
  second section: the release notes are the lines between `## X.Y.Z` and the next `## `
  heading, so notes left under a separate `## Unreleased` would be missing from the
  release.
- **No `## Unreleased`** — prepend a new `## X.Y.Z` section at the very top, under the
  file intro.

Either way the result is one section for the release, directly under the file intro:

```markdown
## X.Y.Z

### Added
- `LinkEvents` sends `pageLoaded` each time Link shows a screen.

### Fixed
- Link no longer opens dark on a light device when no theme is set.
```

Format rules:
- The heading is exactly `## X.Y.Z`: no brackets, no date. `release.yml` looks for that
  line, and the release notes are taken from it.
- No `## Unreleased` section is left behind; the next PR adds a fresh one.
- Group changes under these sub-headings, in this order, omitting empty ones:
  `### Added` (new features), `### Changed` (changes to existing behaviour),
  `### Deprecated` (soon-to-be removed), `### Removed`, `### Fixed`, `### Security`.
  At least one is required.
- Newest version first. Never edit the notes of a version that has a tag.

Writing rules (required, so the notes stay short and human-readable):
- **Short.** One sentence per bullet, about 100 characters at most. A release usually
  fits in 1–5 bullets; merge related commits into one bullet.
- **For the reader.** Say what the developer can now do, what behaves differently, or
  what they must change. Not how it was implemented.
- **Plain words.** Name public API in backticks (`LinkConfiguration`, `LinkExit`). No internal
  classes or files, commit hashes or author names.
- **No tickets.** Never mention a ticket in the notes: no ticket IDs (`PRG-123`), ticket
  links, or PR or issue numbers (`#20`), even when the commit or PR title has one.
- **Breaking changes say what to do:** "`foo` is removed; use `bar`."
- **Leave out** refactors, tests, CI, build and dependency updates, the example app,
  `README.md` and `CLAUDE.md` changes, unless a developer using the SDK would notice.
  If nothing is consumer-visible, write one bullet, e.g. under `### Fixed`:
  "Internal fixes; no API or behaviour changes."

| ❌ Not this | ✅ This |
|---|---|
| Modified getLinkIntent() to pass THEME extra to LinkActivity (PRG-1234, #50) | `LinkConfiguration` takes a `theme` for light, dark or system UI. |
| Bump a dependency to a new patch version | *(left out)* |
| Fixed bug | Link no longer opens dark on a light device when no theme is set. |

Before reporting, reread the section as an app developer and rewrite any bullet that
breaks these rules. Then check it for ticket references and remove every one this
prints (a name that only looks like one, such as `UTF-8`, can stay):

```bash
awk -v v="X.Y.Z" '$0 == "## " v {f=1; next} f && /^## /{exit} f' CHANGELOG.md \
  | grep -nE '\b[A-Z][A-Z0-9]+-[0-9]+\b|#[0-9]+|linear\.app|atlassian\.net'
```

---

### Step 5 — Report to the user

After writing the files, summarise:

```
Bumped version: 3.2.0 → 3.3.0  (MINOR)

Reason: new fields added to LinkConfiguration (language, displayFiatCurrency, theme),
        new LinkTheme enum, new Language.kt and Theme.kt utility files.

Files updated:
  • gradle/libs.versions.toml  (mesh-link version)
  • CHANGELOG.md               (## Unreleased renamed to ## 3.3.0)

Release notes:

### Added
- `LinkEvents` sends `pageLoaded` each time Link shows a screen.
```

Always print the new changelog section as above, so the user can review the notes
before committing.

Then ask the user:

> Would you like me to commit these changes?

If they say yes, stage only the two modified files and create a commit:

```bash
git add gradle/libs.versions.toml CHANGELOG.md
git commit -m "chore: bump version to X.Y.Z"
```

If they say no, leave the files as-is.
