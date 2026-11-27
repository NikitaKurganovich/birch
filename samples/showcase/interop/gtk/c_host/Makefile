CC ?= cc
CFLAGS := -std=c11 -Wall -Wextra -Wpedantic $(shell pkg-config --cflags gtk4)
GTK_LIBS := $(shell pkg-config --libs gtk4)
BIRCH_LIB_DIR := $(abspath ../build/bin/linuxX64/debugShared)
TARGET := build/birch-interop-gtk-host

.PHONY: all clean run

all: $(TARGET)

$(TARGET): main.c birch_interop_gtk.h
	@mkdir -p $(dir $@)
	$(CC) $(CFLAGS) main.c -o $@ -L$(BIRCH_LIB_DIR) -lbirch_interop_gtk $(GTK_LIBS) -Wl,-rpath,$(BIRCH_LIB_DIR)

run: $(TARGET)
	./$(TARGET)

clean:
	rm -rf build
