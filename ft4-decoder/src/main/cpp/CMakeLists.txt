cmake_minimum_required(VERSION 3.22.1)

# Declares and names the project.
project("ft4-decoder")

# Creates and names a library, sets it as either STATIC
# or SHARED, and provides the relative paths to its source code.
add_library( # Sets the name of the library.
        ft4-decoder

        # Sets the library as a shared library.
        SHARED

        # Provides a relative path to your source file(s).
        ft4_decoder.cpp)

# Find required libraries
find_library( # Sets the name of the path variable.
        log-lib

        # Specifies the name of the NDK library that
        # you want CMake to locate.
        log)

# Link to the dsp-core library
find_library(dsp-core-lib
        dsp-core
        PATHS ${CMAKE_CURRENT_SOURCE_DIR}/../../../dsp-core/build/intermediates/cxx/${CMAKE_BUILD_TYPE}
        NO_DEFAULT_PATH)

# Specifies the target library to link to your target library.
target_link_libraries( # Specifies the target library.
        ft4-decoder

        # Links the target library to the log library
        # included in the NDK.
        ${log-lib})
