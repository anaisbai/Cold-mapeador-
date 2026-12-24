package com.mapeador;

import com.mapeador.IMouse;

interface IShell {
    void destroy() = 16777114;
    void touch(int id, int action, float x, float y) = 1;
    void listen(IMouse callback) = 2;
    void setGrab(boolean on) = 3;
}