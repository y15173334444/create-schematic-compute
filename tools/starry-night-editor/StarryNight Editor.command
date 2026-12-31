#!/bin/bash
# 从 Finder 打开，首次运行时构建。 / Launch from Finder and build on first use.
exec "$(dirname "$0")/editor.sh" open
