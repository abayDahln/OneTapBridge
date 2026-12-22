package com.example.onetapbridge;

import com.example.onetapbridge.IGestureListener;

interface IInputService {
    void destroy() = 16777114;
    String testInputAccess() = 1;

    void startListening(IGestureListener listener) = 2;
    void stopListening() = 3;
}
