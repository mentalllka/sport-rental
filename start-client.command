#!/bin/bash
set -eu
cd "$(dirname "$0")"
./mvnw javafx:run
