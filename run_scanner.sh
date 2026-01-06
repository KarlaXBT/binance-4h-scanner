#!/bin/bash

# Check if JSON jar exists
if [ ! -f "./lib/json-20240303.jar" ]; then
    echo "ERROR: JSON library not found in ./lib/"
    exit 1
fi

# Compile
echo "Compiling BinanceSwingScannerGUI.java..."
javac -cp "./lib/json-20240303.jar" BinanceSwingScannerGUI.java

if [ $? -ne 0 ]; then
    echo "Compilation failed."
    exit 1
fi

# Run
echo "Running BinanceSwingScannerGUI..."
java -cp ".;./lib/json-20240303.jar" BinanceSwingScannerGUI
