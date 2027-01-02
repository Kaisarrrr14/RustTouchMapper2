// IRustTouchService.aidl
package com.touchmapper.alpha;

/**
 * Interface for communication with Rust Touch Engine Shizuku User Service.
 * Runs in Shizuku UserService process under ADB shell (UID 2000) or Root (UID 0).
 */
interface IRustTouchService {
    int getVersion();
    boolean ping();
    String sendCommand(in String commandJson);
    boolean updateProfile(in String profileJson);
    boolean startMapping();
    boolean stopMapping();
    boolean isMappingRunning();
    void destroy();
}
