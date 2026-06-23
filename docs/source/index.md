# FlipJump

**The official FlipJump documentation.** FlipJump is a one-instruction esoteric programming language — the only instruction is `a;b`: flip the bit at address `a`, then jump to address `b`. Despite the minimalism, a substantial [standard library](stl/index.md) implements variables, arithmetic, I/O, pointers, and a stack on top of self-modifying code.

```{button-link} https://fj.tomhe.app
:color: primary
:expand:

🚀 Try FlipJump in your browser — fj.tomhe.app
```

:::{admonition} New in 1.5.0
:class: tip

- ⚡ **Native interpreter engine** — ~300M FlipJump ops/second, prebuilt in the wheels and used automatically. [Details →](reference/cli.md#interpreter-engines)
- 🖥️ **Interactive IO** — `fj --run prog.fjm --io pc` opens a window with a live keyboard and a 256-color screen. [Details →](reference/cli.md#choosing-an-io-device)
- 🐞 **CLI debugger** — breakpoints, single-step/skip, and memory/variable inspection. [Details →](reference/cli.md#debugging)
- 📚 **New STL macros** — `hex.abs`, `hex.fill_bytes`, `hex.copy_bytes`. [Standard library →](stl/index.md)
:::

## Where to start

::::{grid} 1 1 2 2
:gutter: 3

:::{grid-item-card} 🌱 New to FlipJump?
:link: getting-started/index
:link-type: doc

Install, run "Hello World", and learn the program skeleton.
:::

:::{grid-item-card} 📖 Language reference
:link: language/index
:link-type: doc

The single instruction, expression syntax, macros, namespaces, I/O.
:::

:::{grid-item-card} 📚 Standard library
:link: stl/index
:link-type: doc

Auto-generated reference for every macro in `flipjump/stl/`.
:::

:::{grid-item-card} 🍳 Cookbook
:link: cookbook/index
:link-type: doc

Ten short recipes: hello world, echo, decimal print, branches, loops, swap, add, function call.
:::

:::{grid-item-card} 📝 Examples
:link: examples/index
:link-type: doc

Hello World, prime sieve, calculator, quine — annotated.
:::

:::{grid-item-card} 🛠️ Companion tools
:link: tools/index
:link-type: doc

The browser IDE, the c2fj (C) and bf2fj (Brainfuck) compilers, the Claude skill, editor highlighting for VS Code & JetBrains, a Ghidra extension for `.fjm` binaries, and the upstream repo & esolangs references.
:::

::::

## External links

- The [upstream `flip-jump` repository](https://github.com/tomhea/flipjump) for the language implementation, examples, and tests.
- The [esolangs.org wiki entry](https://esolangs.org/wiki/FlipJump) for background and design commentary.

## IDE plugins

Get `.fj` syntax highlighting in your editor — the same `fj-dark` colours as the [browser IDE](tools/ide.md) and these docs:

- **VS Code** — [FlipJump on the VS Code Marketplace](https://marketplace.visualstudio.com/items?itemName=flipjump.flipjump).
- **JetBrains IDEs** (IntelliJ IDEA, PyCharm, CLion, …) — [FlipJump on the JetBrains Marketplace](https://plugins.jetbrains.com/plugin/32134-flipjump).

See [Editor syntax highlighting](tools/editor-highlighting.md) for install details.

```{toctree}
:maxdepth: 2
:hidden:

getting-started/index
cookbook/index
language/index
stl/index
reference/index
examples/index
tools/index
```
