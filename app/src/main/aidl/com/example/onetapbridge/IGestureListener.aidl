package com.example.onetapbridge;

/**
 * Callback dari UserService ke aplikasi utama.
 * UserService tidak bisa menampilkan Toast sendiri (proses app_process),
 * jadi hasil gestur dikirim balik lewat interface ini.
 */
oneway interface IGestureListener {
    void onGesture(String gesture);
}
