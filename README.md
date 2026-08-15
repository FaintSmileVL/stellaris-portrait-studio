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
dedupe --mod DIR                  remove those copies and close the gap in numbering
fill --mod DIR --set NAME         spread your folders across every slot of a set
fix --mod DIR                     override vanilla portraits that a texturefile cannot replace
import --mod DIR --from DIR --name NAME --slot SLOT
roles --mod DIR --slot NAME       own portraits for the ruler, commanders, scientists, population
reorganize --mod DIR              lay the pictures out as CLASS/set/slot, rewriting the paths
cutout --from DIR --to DIR        cut the figures out of art sheets, dropping the flat background
restore --mod DIR [--stamp NAME]  undo a change the tool applied
```

`cutout` turns downloaded art into portraits: it lifts the background of a sheet, splits what is
left into separate figures — a sheet often holds two poses, a prop and a signature — and saves each
as a transparent PNG. The tolerance is measured on the sheet itself, so pale clothing survives where
a fixed threshold would swallow it; the paper is read as a sloped plane, so a gradient and the floor
under the figure come off too; and a sheet with white margins around tinted paper is cleared layer
by layer. Background locked inside the drawing — between tentacles, inside a wing, between the legs
— is cleared as well, which `--keep-holes` turns off for a figure painted in the colour of the paper.
Sheets painted over a scene are reported and left alone, and so are photos pasted into a sheet,
which are recognised by filling their rectangle edge to edge. The *Cut out* tab does the same with
the figures in front of you: tick the ones worth keeping, drop the props and signatures, and the
folder they land in is the one Import opens next.

Colour only goes so far. Grass at the feet, a frame around the sheet and the artist's signature are
the same paint as the dress, and a figure painted in the colour of the paper reads as background.
*Fix up* on a figure is where you settle that by hand, one click at a time: wipe a leftover patch,
keep only what you clicked, bring back paint that was taken off, or drag a box to crop to it or
clear it. Ctrl+Z takes back the last click.

Where colour cannot help at all — a character standing in a swirl of effects, a painted backdrop —
there is a neural net that understands where the character is. It runs on your own machine: no
account, no fees, nothing sent anywhere, and no internet beyond the one download. That download is
about 260 MB (the model and its runtime), it goes to your user data folder, and the tab offers it
when you pick that mode; `model --download` does the same from the command line. Expect a second or
two per sheet against the instant colour pass, which is why it is a choice rather than the default —
and why *Fix up* can call it on a single figure that came out wrong, leaving the rest as they were.

Inside *Fix up* the model works two ways. *Redo with the neural net* goes back to the sheet and cuts
that figure out afresh. *Refine what is here* runs it over the figure in its current state instead,
keeping every edit you made: a pass can only take away, never bring back, so a colour pass, a wipe
by hand and two runs of the model stack up rather than undo each other.

The split into figures happens before anyone looks at it, and it can go wrong in ways a cropped
piece cannot recover from — a character cut in half, a head left as a piece of its own. *Take the
whole sheet* undoes that decision: the figure becomes the entire sheet again, and everything else
is available from there. A pass of the model on it, then *Split apart*, and the sheet is divided
along what actually holds together rather than along colour. Two characters standing over each other
survive even that, and for them there is the lasso: draw around one and keep only him, or send him
into a picture of his own and leave this one alone.

Nothing is written until you pass `--apply` (or press Apply in the UI), and the previous versions
of every touched file go to `.sps-backup` inside the mod. Every applied change leaves a restore
point there: `restore` lists them, shows what each one touched, and puts the mod back — files the
tool created are removed, files it overwrote or deleted come back. The same list is behind
*Undo a change* on the coverage screen.

## Security

The interface is a web page, so the app runs a web server — and a web server that reads your disk
and rewrites your mod is worth being strict about.

**Nothing on the network can reach it.** The socket is bound to `127.0.0.1`, never `0.0.0.0`. To
another machine — on your LAN or from the internet — the port does not exist: the connection is
refused before the app ever sees it, and a router has nothing to forward. `netstat` shows
`TCP 127.0.0.1:PORT LISTENING`, not `0.0.0.0:PORT`.

**The browser is the other way in**, and it is the one worth guarding. Any page you have open can
send requests to `localhost`, and with a DNS record of its own it can choose the name they arrive
under. So an API call is answered only when all of it holds: it carries the secret printed at
startup (a fresh 128-bit value each run, never stored), it comes from a loopback address, and its
`Host` and `Origin` name us **exactly** — host and port both. Exactly, because
`127.0.0.1.example.com` can be pointed at the loopback address, and a prefix or substring check
would take it for ours; up to 1.2.0 it did. The secret is compared in constant time.

**Outbound**, the app talks to the network once and only if asked: downloading the segmentation
model and its runtime when you choose that mode. No telemetry, no update checks; your pictures and
your mod never leave the machine.

## Building

```
./gradlew test          # unit tests
./gradlew releaseZip    # self-contained app for the current platform
./gradlew :app:fatJar   # universal jar, needs Java 17+
```

## Status

Version 1.2.1, tested against Stellaris 4.4.6 on a mod of 2970 portraits. The interface speaks ten
languages and follows the system one.

Since 1.0 the tool also makes the portraits, not just arranges them. 1.1 added cutting figures out
of art sheets and fixing them up by clicking; 1.2 added the neural net for the sheets colour cannot
read. On the 46 sheets it was written against, 30 come out best from the colour pass and 16 from the
model — the choice is per sheet, and both are one button apart.

What the probes established about portrait groups, since the wiki still documents 3.3:

- The contexts `game_setup`, `species`, `pop`, `leader` and `ruler` are independent; the order of
  sections in a file does not matter.
- `set` clears the list, `add` appends. An empty `set = { portraits = { } }` clears it outright,
  which vanilla never does but the engine accepts.
- A condition is only honoured inside `add`. Several `set` blocks with conditions hand everyone the
  first list, as if the condition were never read.
- Leader classes in 4.x are `commander`, `official`, `scientist` and `envoy`; the old `admiral`,
  `general` and `governor` fail silently.

## License

MIT
