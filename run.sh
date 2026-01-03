#!/bin/bash

# Compile the Java code with the JSON library in lib/
javac -cp "./lib/json-20240303.jar" BinanceFuturesSwingScanner.java

# Run the compiled Java program with the JSON library in lib/
java -cp ".;./lib/json-20240303.jar" BinanceFuturesSwingScanner 
