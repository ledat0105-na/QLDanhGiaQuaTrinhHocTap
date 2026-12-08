#!/usr/bin/env bash
set -euo pipefail

# Build standalone Server artifact bundle (without client)
./gradlew :server:installUnifiedServerDist
echo "Server bundle ready at: server/build/install/unified-server/"
