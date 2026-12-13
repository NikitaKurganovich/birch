CC ?= cc
PKG_CONFIG ?= $(if $(BIRCH_GTK_PKG_CONFIG),$(BIRCH_GTK_PKG_CONFIG),pkg-config)
BUILD_TYPE ?= debug
ifeq ($(BUILD_TYPE),release)
  SHARED_CONFIG := releaseShared
else
  SHARED_CONFIG := debugShared
endif

UNAME_S := $(shell uname -s)
ifneq (,$(findstring MINGW,$(UNAME_S))$(findstring MSYS,$(UNAME_S))$(findstring CYGWIN,$(UNAME_S)))
  TARGET_DIR := mingwX64
  TARGET := build/birch-interop-gtk-host.exe
  BIRCH_LIB_DIR := $(abspath ../build/bin/$(TARGET_DIR)/$(SHARED_CONFIG))
  LINK_BIRCH := "$(BIRCH_LIB_DIR)/birch_interop_gtk.dll"
else ifeq ($(UNAME_S),Darwin)
  TARGET_DIR := macosArm64
  TARGET := build/birch-interop-gtk-host
  BIRCH_LIB_DIR := $(abspath ../build/bin/$(TARGET_DIR)/$(SHARED_CONFIG))
  LINK_BIRCH := -L"$(BIRCH_LIB_DIR)" -lbirch_interop_gtk -Wl,-rpath,"$(BIRCH_LIB_DIR)"
else
  TARGET_DIR := linuxX64
  TARGET := build/birch-interop-gtk-host
  BIRCH_LIB_DIR := $(abspath ../build/bin/$(TARGET_DIR)/$(SHARED_CONFIG))
  LINK_BIRCH := -L"$(BIRCH_LIB_DIR)" -lbirch_interop_gtk -Wl,-rpath,"$(BIRCH_LIB_DIR)"
endif

CFLAGS := -std=c11 -Wall -Wextra -Wpedantic $(shell "$(PKG_CONFIG)" --cflags gtk4)
GTK_LIBS := $(shell "$(PKG_CONFIG)" --libs gtk4)

.PHONY: all clean run

all: $(TARGET)

$(TARGET): main.c birch_interop_gtk.h
	@mkdir -p $(dir $@)
	$(CC) $(CFLAGS) main.c -o $@ $(LINK_BIRCH) $(GTK_LIBS)

run: $(TARGET)
	./$(TARGET)

clean:
	rm -rf build
