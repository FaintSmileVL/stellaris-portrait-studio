# Contributing

Patches are welcome. The notes below are the things that are not obvious from reading the code,
and a few decisions that were made deliberately and should not be undone by accident.

## Build and run

Java 17, Gradle wrapper, no other setup.

```
./gradlew test          # unit tests
./gradlew releaseZip    # self-contained app for the current platform
./gradlew :app:fatJar   # universal jar, needs Java 17+
```

To try a change by hand, run the jar and open the address it prints — it carries a one-time token,
so the plain port will not let you in:

```
java -jar app/build/libs/app-<version>-all.jar serve --port 8800
```

Add `-Xmx4g` if you are going to use the neural net: the model is held in memory for as long as the
folder is being processed.

## Layout

- `core` — the logic, with no idea that a console or an HTTP server exists. The Paradox parser,
  the scanner, the audit, the operations (distribute, override, import, deduplicate, cut out) and
  the image code.
- `app` — the command line, the local server, the JSON API and the interface under
  `src/main/resources/web`: plain HTML, CSS and JavaScript, no framework, plus ten dictionaries.

`core` never prints and never writes to disk. Operations return a `ChangeSet`, and only `Applier`
puts it on disk.

## Decisions to leave alone

**Every write goes through `Applier`.** It backs the previous version of each touched file into
`.sps-backup` and writes a manifest, which is what makes *Undo* possible. Writing to the mod
directly from an operation takes that away, and a portrait mod is somebody's month of work.

**`Guard` does not get relaxed.** The interface is a web page, so any other page in the browser can
send requests to `localhost` and, with a DNS record of its own, choose the name they arrive under.
A request is answered only if the token matches (compared in constant time), the peer is a loopback
address, and `Host` and `Origin` name us exactly, host and port both — a prefix check let
`127.0.0.1.example.com` through once already.

**No JSON library.** `Json` builds responses by hand because the answers are simple and a
dependency would drag half the module graph into the packaged runtime.

**Images are PNG and whatever ImageIO reads.** A DDS reader has been proposed more than once and
measured instead: across 86 Workshop mods, three declare a `texturefile` at all and none of them
points at a live `.dds`. Vanilla portraits are 3D models, so there is no 2D sprite to show next to
yours either. The numbers are in the javadoc of `Images`.

**The order of pictures in a folder is the numbering of portraits.** Anything that processes a
folder in parallel has to hand results back in the original order.

**A value the user typed is not second-guessed.** Tolerance, threshold, name: when someone spells
it out, silently substituting a "better" one is a bug, not a courtesy.

## Interface and translations

A key lives in all ten dictionaries under `web/i18n/` or the build fails: `TranslationsTest`
compares the key sets and reports both what is missing and what is extra. Keys are named by family —
`action.*`, `tip.*`, `tab.*`, `cutout.*`, `model.*` — so put a new one where its neighbours live.

`PageWiringTest` catches the mistakes a browser will not: an element the script asks for that the
page does not have, a `data-i18n` or `data-tip` naming a key no dictionary answers, and code left
below a `return`.

The markup is English; the translation is substituted at runtime. `applyLanguage` assigns
`textContent`, so an element carrying `data-i18n` cannot hold child elements — they would be wiped
on the first language change.

## Tests

`./gradlew test` sometimes reports `BUILD SUCCESSFUL` without saying how many tests ran; the count
is in `*/build/test-results/test/`. `SegmenterTest` steps aside when the model is not installed,
which is normal on a machine that has never downloaded it.

Tests alone are not enough for the image code. If you touch cutting, retouching or scaling, look at
the result: a change that keeps every test green can still eat a hand or leave a halo.

## Commits and pull requests

One line, in English, saying what the change does. Details belong in the pull request, not in the
commit body. Commit each finished piece rather than piling them up.

Before opening a pull request: tests green, new strings in all ten dictionaries, and — for anything
touching the interface — a note on what you clicked to check it.
