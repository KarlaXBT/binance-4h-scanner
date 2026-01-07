#!/bin/bash

# Set output directory
OUT_DIR="./out"
LIB_DIR="./lib"
JSON_JAR="$LIB_DIR/json-20240303.jar"

# Check if JSON jar exists
if [ ! -f "$JSON_JAR" ]; then
    echo "ERROR: JSON library not found in $LIB_DIR/"
    exit 1
fi

# Create output folder if it doesn't exist
mkdir -p "$OUT_DIR"

# Compile
echo "Compiling BinanceSwingScannerGUI.java to $OUT_DIR..."
javac -d "$OUT_DIR" -cp "$JSON_JAR" BinanceSwingScannerGUI.java

if [ $? -ne 0 ]; then
    echo "Compilation failed."
    exit 1
fi

# Run (Windows uses ; as classpath separator)
echo "Running BinanceSwingScannerGUI..."
java -cp "$OUT_DIR;$JSON_JAR" BinanceSwingScannerGUI
