# Native Desktop Sample (C11 + raylib)

Direct C11 + raylib equivalent of Birch's `DemoSelection` sample app (`Counter`, `Animation`, `Layout`, and `Scroll`). Supports **Linux**, **macOS**, and **Windows**.

## Build & Run (`make`)

```bash
make -C samples/native/desktop release    # builds build/release/birch-native
make -C samples/native/desktop debug      # builds build/debug/birch-native
make -C samples/native/desktop run        # builds release and launches
```

If raylib is installed in a custom location, override `RAYLIB_ROOT`:

```bash
make -C samples/native/desktop RAYLIB_ROOT=/opt/raylib release
```

## Build & Run (`CMake`)

```bash
cmake -S samples/native/desktop -B samples/native/desktop/build-cmake -DCMAKE_BUILD_TYPE=Release
cmake --build samples/native/desktop/build-cmake
```

## Fonts

At startup `src/main.c` probes `birch-raylib/fonts/NotoSans-{Regular,SemiBold}.ttf` relative to the working directory or executable path, falling back cleanly to raylib's built-in font if not found.
