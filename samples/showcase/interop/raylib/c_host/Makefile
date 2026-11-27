CC ?= cc
CFLAGS := -std=c11 -Wall -Wextra -Wpedantic -I/home/linuxbrew/.linuxbrew/include
RAYLIB_LIBDIR := /home/linuxbrew/.linuxbrew/lib
BIRCH_LIB_DIR := $(abspath ../build/bin/linuxX64/debugShared)
TARGET := build/birch-interop-raylib-host

.PHONY: all clean run

all: $(TARGET)

$(TARGET): main.c birch_interop_raylib.h
	@mkdir -p $(dir $@)
	$(CC) $(CFLAGS) main.c -o $@ -L$(BIRCH_LIB_DIR) -lbirch_interop_raylib -L$(RAYLIB_LIBDIR) -lraylib -lm -Wl,-rpath,$(BIRCH_LIB_DIR) -Wl,-rpath,$(RAYLIB_LIBDIR)

run: $(TARGET)
	./$(TARGET)

clean:
	rm -rf build
