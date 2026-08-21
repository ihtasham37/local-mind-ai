cmake_minimum_required(VERSION 3.22.1)

project("localmind_jni")

# Set C++ standard
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# 1. Integrate llama.cpp
# The GitHub Action clones llama.cpp into this directory.
# If it exists, we add it as a subdirectory to build it as part of our project.
set(LLAMA_DIR ${CMAKE_CURRENT_SOURCE_DIR}/llama.cpp)

if(EXISTS ${LLAMA_DIR}/CMakeLists.txt)
    # Disable unneeded llama.cpp targets to speed up Android build
    set(LLAMA_BUILD_TESTS OFF CACHE BOOL "Disable tests" FORCE)
    set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "Disable examples" FORCE)
    set(LLAMA_BUILD_SERVER OFF CACHE BOOL "Disable server" FORCE)
    
    # Add llama.cpp directory
    add_subdirectory(${LLAMA_DIR} llama)
    set(LLAMA_FOUND TRUE)
else()
    message(WARNING "llama.cpp not found in ${LLAMA_DIR}. Native library will compile but won't link llama.")
    set(LLAMA_FOUND FALSE)
endif()

# 2. Build our JNI Bridge
add_library(
    localmind_jni
    SHARED
    llama_jni.cpp
)

target_include_directories(
    localmind_jni
    PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}
    ${LLAMA_DIR}/include
    ${LLAMA_DIR}/common
    ${LLAMA_DIR}
)

# 3. Link libraries
# Include Android's native logging and base libraries
target_link_libraries(
    localmind_jni
    android
    log
)

# Link the actual llama library if found
if(LLAMA_FOUND)
    target_link_libraries(
        localmind_jni
        llama
    )
endif()
