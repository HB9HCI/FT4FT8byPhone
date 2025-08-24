cmake_minimum_required(VERSION 3.22.1)

# Declares and names the project.
project("audio-processing")

# Creates and names a library, sets it as either STATIC
# or SHARED, and provides the relative paths to its source code.
add_library( # Sets the name of the library.
        audio-processing

        # Sets the library as a shared library.
        SHARED

        # Provides a relative path to your source file(s).
        audio_processing.cpp)

# Find required libraries
find_library( # Sets the name of the path variable.
        log-lib

        # Specifies the name of the NDK library that
        # you want CMake to locate.
        log)

# OpenSL ES for audio processing
find_library(opensles-lib
        OpenSLES)

# Specifies the target library to link to your target library.
target_link_libraries( # Specifies the target library.
        audio-processing

        # Links the target library to the log library
        # included in the NDK.
        ${log-lib}
        ${opensles-lib})
