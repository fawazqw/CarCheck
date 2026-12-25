package com.syu.ipc;

import com.syu.ipc.IModuleCallback;

// The order gives the calls their numbers: 1 cmd, 2 get, 3 register, 4 unregister.
interface IRemoteModule {
    oneway void cmd(int code, in int[] ints, in float[] floats, in String[] texts);
    int get(int code, in int[] ints, in float[] floats, in String[] texts);
    void register(IModuleCallback callback, int code, int now);
    void unregister(IModuleCallback callback, int code);
}
