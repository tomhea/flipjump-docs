# Companion tools and resources

Places to go beyond this docs site:

::::{grid} 1 1 2 2
:gutter: 3

:::{grid-item-card} 🌐 FlipJump IDE
:link: ide
:link-type: doc

Browser-based editor, compiler, and runtime. Write FlipJump, hit Run, see output — no install required.

**[fj.tomhe.app →](https://fj.tomhe.app)**
:::

:::{grid-item-card} 🅒 c2fj
:link: c2fj
:link-type: doc

C-to-FlipJump compiler. Pipeline: C → RISC-V → FlipJump.

`pip install c2fj`
:::

:::{grid-item-card} 🤖 FlipJump Claude Skill
:link: claude-skill
:link-type: doc

A Claude Code / Agent SDK skill that teaches Claude to write, debug, and verify FlipJump programs end-to-end against the `fj` CLI.

`/plugin install flipjump@tomhe`
:::

:::{grid-item-card} 🎨 Editor syntax highlighting
:link: editor-highlighting
:link-type: doc

Highlight `.fj` files in VS Code and JetBrains IDEs with the same `fj-dark` colours as the IDE and these docs, plus Ctrl+click go-to-definition for macros.

**[VS Code Marketplace →](https://marketplace.visualstudio.com/items?itemName=flipjump.flipjump)** · **[JetBrains Marketplace →](https://plugins.jetbrains.com/plugin/32134-flipjump)**
:::

:::{grid-item-card} 🐲 Ghidra extension
:link: ghidra-extension
:link-type: doc

Reverse-engineer compiled `.fjm` binaries in Ghidra — a loader, SLEIGH processor, and analyzer for the one-instruction machine.

**[Install →](ghidra-extension.md#how-to-install)**
:::

:::{grid-item-card} 🧠 bf2fj
:link: bf2fj
:link-type: doc

Brainfuck-to-FlipJump compiler with four optimisation passes.

`pip install bf2fj`
:::

:::{grid-item-card} 🐙 flip-jump on GitHub
:link: flip-jump
:link-type: doc

The upstream repo: language implementation, standard library, example programs, tests, the GitHub wiki.
:::

:::{grid-item-card} 📜 esolangs.org/FlipJump
:link: esolangs
:link-type: doc

Background commentary on the language design, computational classification, and links to related single-instruction languages.
:::

::::

```{toctree}
:hidden:

ide
c2fj
claude-skill
editor-highlighting
ghidra-extension
bf2fj
flip-jump
esolangs
```

The IDE is the easiest entry point — no local install. The compilers (c2fj, bf2fj) let you target FlipJump from higher-level languages. The editor extensions add `.fj` highlighting and navigation, and the Ghidra extension goes the other way — reverse-engineering compiled `.fjm` binaries. The upstream repo is where issues, contributions, and the language implementation live. The esolangs page is the canonical external reference.
