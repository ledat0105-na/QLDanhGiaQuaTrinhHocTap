#!/usr/bin/env bash
set -euo pipefail

# Build standalone Client Swing artifact bundle (without server)
./gradlew :client:installDist
echo "Client bundle ready at: client/build/install/client/"
