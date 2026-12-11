CC ?= cc
CFLAGS := -std=c11 -Wall -Wextra -Wpedantic $(shell pkg-config --cflags gtk4)
GTK_LIBS := $(shell pkg-config --libs gtk4)
BIRCH_LIB_DIR := $(abspath ../build/bin/linuxX64/debugShared)
TARGET := build/birch-interop-gtk-host
RESOURCE_DIR := $(abspath .)
RESOURCE_SOURCE := $(RESOURCE_DIR)/gtk_res.c

.PHONY: all clean run

all: $(TARGET)

$(TARGET): main.c birch_interop_gtk.h $(RESOURCE_SOURCE)
	@mkdir -p $(dir $@)
	$(CC) $(CFLAGS) -I$(RESOURCE_DIR) main.c $(RESOURCE_SOURCE) -o $@ -L$(BIRCH_LIB_DIR) -lbirch_interop_gtk $(GTK_LIBS) -Wl,-rpath,$(BIRCH_LIB_DIR)

run: $(TARGET)
	./$(TARGET)

clean:
	rm -rf build
