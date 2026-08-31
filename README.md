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

What you picked is remembered by the app, not by the browser: game, mod, companions, language and
the folders you last opened come back on the next launch, even though the stand takes a free port
and opens on a different address every time. The coverage table also says where each set comes
from — the base game, or a DLC that not every player owns.

Changed your mind about a set you filled? *Clear* in its coverage row takes your portraits back
out — the pictures and the lines in the rules alike — and the slots show vanilla again. Open a slot
to drop single portraits instead, and a set of your own goes away whole, together with its category
and its name. Every removal is backed up like any other change, so *Undo a change* brings it back.

The same operations are available from the command line:

```
audit --mod DIR [--also DIR]      coverage and problems
duplicates --mod DIR              images that are byte-identical under different names
dedupe --mod DIR                  remove those copies and close the gap in numbering
fill --mod DIR --set NAME         spread your folders across every slot of a set
fix --mod DIR                     override vanilla portraits that a texturefile cannot replace
import --mod DIR --from DIR --name NAME --slot SLOT
clean --mod DIR --target SLOT [--only NAME,NAME]
                                  take your portraits back out: the slot goes vanilla again
roles --mod DIR --slot NAME       own portraits for the ruler, commanders, scientists, population
reorganize --mod DIR              lay the pictures out as CLASS/set/slot, rewriting the paths
folders --mod DIR                 rename image folders the engine mistakes for vanilla ones
cutout --from DIR --to DIR        cut the figures out of art sheets, dropping the flat background
restore --mod DIR [--stamp NAME]  undo a change the tool applied
```

## Turning art into portraits

`cutout` lifts the background off a sheet, splits what is left into separate figures — a sheet often
holds two poses, a prop and a signature — and saves each as a transparent PNG. Background locked
inside the drawing, between tentacles or inside a wing, is cleared as well; `--keep-holes` turns
that off for a figure painted in the colour of the paper. Sheets painted over a scene are reported
and left alone. The *Cut out* tab does the same with the figures in front of you: tick the ones
worth keeping, drop the props and signatures, and the folder they land in is the one Import opens
next.

Colour only goes so far. Grass at the feet, a frame around the sheet and the artist's signature are
the same paint as the dress. *Fix up* on a figure is where you settle that by hand, one click at a
time: wipe a leftover patch, keep only what you clicked, bring back paint that was taken off, or
drag a box to crop to it or clear it. Ctrl+Z takes back the last click.

Where colour cannot help at all — a character standing in a swirl of effects, a painted backdrop —
there is a neural net that understands where the character is. It runs on your own machine: no
account, no fees, nothing sent anywhere, and no internet beyond one download of about 260 MB, which
the tab offers when you pick that mode (`model --download` does the same from the command line).
Expect a second or two per sheet against the instant colour pass — which is why it is a choice
rather than the default, and why *Fix up* can call it on a single figure that came out wrong.

Inside *Fix up* the model works two ways. *Redo with the neural net* goes back to the sheet and cuts
that figure out afresh. *Refine what is here* runs it over the figure in its current state instead,
keeping every edit you made: a pass can only take away, never bring back, so a colour pass, a wipe
by hand and two runs of the model stack up rather than undo each other.

The split into figures happens before anyone looks at it, and it can go wrong in ways a cropped
piece cannot recover from — a character cut in half, a head left as a piece of its own. *Take the
whole sheet* undoes that decision: the figure becomes the entire sheet again. A pass of the model
on it, then *Split apart*, and the sheet is divided along what actually holds together rather than
along colour. Two characters standing over each other survive even that, and for them there is the
lasso: draw around one and keep only him, or send him into a picture of his own.

## Undo

Nothing is written until you pass `--apply` (or press Apply in the UI), and the previous versions
of every touched file go to `.sps-backup` inside the mod. Every applied change leaves a restore
point there: `restore` lists them, shows what each one touched, and puts the mod back — files the
tool created are removed, files it overwrote or deleted come back. The same list is behind
*Undo a change* on the coverage screen.

## What the game actually does

Probed in 4.4.6, because the wiki still documents 3.3:

- The contexts `game_setup`, `species`, `pop`, `leader` and `ruler` are independent; the order of
  sections in a file does not matter.
- `set` clears the list, `add` appends. An empty `set = { portraits = { } }` clears it outright,
  which vanilla never does but the engine accepts.
- A condition is only honoured inside `add`. Several `set` blocks with conditions hand everyone the
  first list, as if the condition were never read.
- Leader classes in 4.x are `commander`, `official`, `scientist` and `envoy`; the old `admiral`,
  `general` and `governor` fail silently.

## Privacy

The interface is a web page, so the app runs a web server — but only for you. It is bound to
`127.0.0.1`, so nothing on the network can reach it, and every request has to carry a secret printed
at startup, fresh on each run. The app talks to the internet once and only if you ask: downloading
the neural net when you pick that mode. No telemetry, no update checks; your pictures and your mod
never leave the machine.

## Version

1.5.0, tested against Stellaris 4.4.6 on a mod of 10378 portraits. The interface speaks ten
languages and follows the system one.

## License

MIT
