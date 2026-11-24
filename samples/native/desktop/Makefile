CC ?= cc
CFLAGS_COMMON := -std=c11 -Wall -Wextra -Wpedantic

ifeq ($(OS),Windows_NT)
  EXE_EXT := .exe
  HOST_OS := windows
else
  EXE_EXT :=
  UNAME_S := $(shell uname -s)
  ifeq ($(UNAME_S),Darwin)
    HOST_OS := macos
  else
    HOST_OS := linux
  endif
endif

# Raylib discovery: RAYLIB_ROOT override -> pkg-config -> conventional prefixes
ifdef RAYLIB_ROOT
  RAYLIB_CFLAGS := -I$(RAYLIB_ROOT)/include
  RAYLIB_LIBDIR := $(RAYLIB_ROOT)/lib
else ifeq ($(shell command -v pkg-config >/dev/null 2>&1 && pkg-config --exists raylib 2>/dev/null && echo yes),yes)
  RAYLIB_CFLAGS := $(shell pkg-config --cflags raylib)
  RAYLIB_LIBDIR := $(shell pkg-config --variable=libdir raylib)
else ifeq ($(HOST_OS),linux)
  ifneq ($(wildcard /home/linuxbrew/.linuxbrew/include/raylib.h),)
    RAYLIB_ROOT_DETECTED := /home/linuxbrew/.linuxbrew
  else ifneq ($(wildcard /usr/local/include/raylib.h),)
    RAYLIB_ROOT_DETECTED := /usr/local
  else
    RAYLIB_ROOT_DETECTED := /usr
  endif
  RAYLIB_CFLAGS := -I$(RAYLIB_ROOT_DETECTED)/include
  RAYLIB_LIBDIR := $(RAYLIB_ROOT_DETECTED)/lib
else ifeq ($(HOST_OS),macos)
  ifneq ($(wildcard /opt/homebrew/include/raylib.h),)
    RAYLIB_ROOT_DETECTED := /opt/homebrew
  else
    RAYLIB_ROOT_DETECTED := /usr/local
  endif
  RAYLIB_CFLAGS := -I$(RAYLIB_ROOT_DETECTED)/include
  RAYLIB_LIBDIR := $(RAYLIB_ROOT_DETECTED)/lib
else
  ifneq ($(wildcard C:/raylib/raylib/include/raylib.h),)
    RAYLIB_ROOT_DETECTED := C:/raylib/raylib
  else
    RAYLIB_ROOT_DETECTED := C:/msys64/mingw64
  endif
  RAYLIB_CFLAGS := -I$(RAYLIB_ROOT_DETECTED)/include
  RAYLIB_LIBDIR := $(RAYLIB_ROOT_DETECTED)/lib
endif

ifeq ($(HOST_OS),linux)
  LDFLAGS_RAYLIB := -L$(RAYLIB_LIBDIR) -lraylib -lm -Wl,-rpath,$(RAYLIB_LIBDIR) -Wl,-rpath,'$$ORIGIN'
else ifeq ($(HOST_OS),macos)
  LDFLAGS_RAYLIB := -L$(RAYLIB_LIBDIR) -lraylib -lm -Wl,-rpath,$(RAYLIB_LIBDIR)
else
  LDFLAGS_RAYLIB := -L$(RAYLIB_LIBDIR) -lraylib -lopengl32 -lgdi32 -lwinmm -luser32 -lshell32 -lm
endif

SRC := src/main.c
RELEASE_BIN := build/release/birch-native$(EXE_EXT)
DEBUG_BIN := build/debug/birch-native$(EXE_EXT)

.PHONY: all release debug run run-debug clean

all: release

release: $(RELEASE_BIN)

debug: $(DEBUG_BIN)

$(RELEASE_BIN): $(SRC)
	@mkdir -p $(dir $@)
	$(CC) $(CFLAGS_COMMON) -O2 $(RAYLIB_CFLAGS) $< -o $@ $(LDFLAGS_RAYLIB)

$(DEBUG_BIN): $(SRC)
	@mkdir -p $(dir $@)
	$(CC) $(CFLAGS_COMMON) -O0 -g $(RAYLIB_CFLAGS) $< -o $@ $(LDFLAGS_RAYLIB)

run: $(RELEASE_BIN)
	./$(RELEASE_BIN)

run-debug: $(DEBUG_BIN)
	./$(DEBUG_BIN)

clean:
	rm -rf build
