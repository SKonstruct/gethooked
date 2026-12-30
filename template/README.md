# My mod

A code mod for Spiral Knights, started from the [template](https://github.com/SKonstruct/gethooked/tree/main/template).

```
gradle build                                      # build/distributions/my-mod-1.0.0.zip
gradle checkMod -Pgame="<folder of Spiral Knights>"  # would it start, and what it finds in the game
```

Needs a JDK 24 or newer and Gradle 9.1 or newer. Drop the zip on SKradle's Mods page, switch it on there and start the
game. `/mods` in the game switches it off and on and changes its settings.

Rename: the folder, `rootProject.name`, the package `mymod`, and `id`, `name`, `entry` in `mod.json`.
