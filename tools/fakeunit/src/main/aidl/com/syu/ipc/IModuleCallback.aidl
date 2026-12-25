package com.syu.ipc;

interface IModuleCallback {
    void update(int code, in int[] ints, in float[] floats, in String[] texts);
}
