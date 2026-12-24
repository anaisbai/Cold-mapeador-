package com.mapeador;

oneway interface IMouse {
    void move(int dx, int dy);
    void button(int code, boolean down);
}