# Stellaris Portrait Studio

A desktop tool for Stellaris portrait mods. It reads your installed game, checks what your mod
actually replaces, and shows the parts that silently fall back to vanilla.

Runs as a local web app: launch it, and it opens in your browser. No Java installation required —
the installer ships its own runtime. A command line mode is available for the same operations.

## Why

Portrait mods break in ways the game never reports. Four rules cost the author of *Anime Girls*
an entire debugging session:

- Portrait sets moved to `common/portrait_sets` in 4.0 — the `portraits` block inside
  `common/species_classes` is no longer read.
- `portrait_groups` **merge** instead of replacing. `add = { portraits = { ... } }` keeps the vanilla
  entries in the list; only `set = { ... }` clears them.
- A vanilla portrait defined by an `entity` (3D model) cannot be replaced by adding a `texturefile` —
  the model wins. Only a `portrait_group` under the same name overrides it.
- Prescripted empires reference portrait names directly, bypassing slots. The United Nations of Earth
  ruler is `human_female_05`, which belongs to no set.

The tool finds all four, explains each in plain language, and can fix them.

## Using it

Launch the app and it opens in your browser. Pick your game and mod — both are usually found
automatically — and the coverage screen shows every portrait set with the slots your mod covers.
If a patch or an add-on ships alongside your mod, tick it under the mod list: the game loads them
together, so their portraits count towards coverage as well.

The same operations are available from the command line:

```
audit --mod DIR [--also DIR]      coverage and problems
duplicates --mod DIR              images that are byte-identical under different names
fill --mod DIR --set NAME         spread your folders across every slot of a set
fix --mod DIR                     override vanilla portraits that a texturefile cannot replace
import --mod DIR --from DIR --name NAME --slot SLOT
restore --mod DIR [--stamp NAME]  undo a change the tool applied
```

Nothing is written until you pass `--apply` (or press Apply in the UI), and the previous versions
of every touched file go to `.sps-backup` inside the mod. Every applied change leaves a restore
point there: `restore` lists them, shows what each one touched, and puts the mod back — files the
tool created are removed, files it overwrote or deleted come back. The same list is behind
*Undo a change* on the coverage screen.

## Building

```
./gradlew test          # unit tests
./gradlew releaseZip    # self-contained app for the current platform
./gradlew :app:fatJar   # universal jar, needs Java 17+
```

## Status

Early development. Nothing is released yet.

## License

MIT
