#!/usr/bin/env bash
# Supply legacy GNU cross-tool names expected by upstream configure scripts,
# but resolve them exclusively to the pinned NDK's LLVM tools. Host tools
# retain their normal names and are not replaced.
leaf_android_tool_aliases() {
  local bin="$1" target="$2" aliases="$3"
  mkdir -p "$aliases"
  local tool
  for tool in ar ranlib nm readelf strip objcopy objdump size strings; do
    test -x "$bin/llvm-$tool" || return 1
    ln -sfn "$bin/llvm-$tool" "$aliases/$target-$tool"
  done
  export PATH="$aliases:$bin:$PATH"
  command -v "$target-ranlib"
  command -v "$target-nm"
  command -v "$target-readelf"
}
