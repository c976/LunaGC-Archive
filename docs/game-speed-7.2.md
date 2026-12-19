# Game speed command

`LegacyCommandSyntax` translates `/speed ...` to `/windy speed ...`. The command sends
compiled Lua through the existing Windy packet and permissions `player.windy` /
`player.windy.others`. It assigns the local client's `UnityEngine.Time.timeScale`;
the server clock is unchanged.

```text
/speed list
/speed 0.01x
/speed 0.02
/speed 0.05x
/speed 5x
/speed 10x
/speed 20x
/speed 50x
/speed 75x
/speed 100x
/speed 12.345x
/speed 1x
```

All seventeen presets are listed by `/speed` or `/speed list`. Existing presets
0.1/0.2/0.5/0.75/1/1.5/2/3 remain available. Custom positive finite numbers may end
with `x`, `X` or `×`. Zero, negative values, NaN, infinity and float underflow/overflow
are rejected. Use `1x` to restore normal client simulation speed.

`GameSpeedScript` verifies the SHA-256 of the packaged 1x Lua 5.3 template and writes
the requested double into its constant slot at offset 126. Tests check valid/custom
values and boundaries, template integrity, and byte-for-byte agreement with all eight
previous compiled speed assets.
