package com.example.slideremote

/** キーボードのHIDレポート定義（純Kotlin） */
object HidKeyboard {
    const val REPORT_ID = 1
    const val KEY_RIGHT: Byte = 0x4F
    const val KEY_LEFT: Byte = 0x50
    const val KEY_B: Byte = 0x05
    const val KEY_F: Byte = 0x09
    const val KEY_ESC: Byte = 0x29
    const val KEY_F5: Byte = 0x3E
    const val KEY_HOME: Byte = 0x4A
    const val KEY_END: Byte = 0x4D
    const val KEY_M: Byte = 0x10
    const val KEY_MINUS: Byte = 0x2D
    const val KEY_EQUAL: Byte = 0x2E // 日本語配列のPCでは「^」になるが、スライド側は音量アップとして受け付ける

    /** ブート形式キーボード＋レポートID 1 */
    val DESCRIPTOR: ByteArray = intArrayOf(
        0x05, 0x01,       // Usage Page (Generic Desktop)
        0x09, 0x06,       // Usage (Keyboard)
        0xA1, 0x01,       // Collection (Application)
        0x85, REPORT_ID,  //   Report ID (1)
        0x05, 0x07,       //   Usage Page (Key Codes)
        0x19, 0xE0,       //   Usage Minimum (224)
        0x29, 0xE7,       //   Usage Maximum (231)
        0x15, 0x00,       //   Logical Minimum (0)
        0x25, 0x01,       //   Logical Maximum (1)
        0x75, 0x01,       //   Report Size (1)
        0x95, 0x08,       //   Report Count (8)
        0x81, 0x02,       //   Input (Data,Var,Abs) 修飾キー
        0x95, 0x01,       //   Report Count (1)
        0x75, 0x08,       //   Report Size (8)
        0x81, 0x01,       //   Input (Const) 予約
        0x95, 0x05,       //   Report Count (5)
        0x75, 0x01,       //   Report Size (1)
        0x05, 0x08,       //   Usage Page (LEDs)
        0x19, 0x01,       //   Usage Minimum (1)
        0x29, 0x05,       //   Usage Maximum (5)
        0x91, 0x02,       //   Output (Data,Var,Abs) LED
        0x95, 0x01,       //   Report Count (1)
        0x75, 0x03,       //   Report Size (3)
        0x91, 0x01,       //   Output (Const) 詰め物
        0x95, 0x06,       //   Report Count (6)
        0x75, 0x08,       //   Report Size (8)
        0x15, 0x00,       //   Logical Minimum (0)
        0x25, 0x65,       //   Logical Maximum (101)
        0x05, 0x07,       //   Usage Page (Key Codes)
        0x19, 0x00,       //   Usage Minimum (0)
        0x29, 0x65,       //   Usage Maximum (101)
        0x81, 0x00,       //   Input (Data,Array) キー配列
        0xC0,             // End Collection
    ).map { it.toByte() }.toByteArray()

    /** 8バイトのレポート（レポートIDは含めない）。キー1つを押した状態 */
    fun pressReport(key: Byte, modifiers: Byte = 0): ByteArray =
        byteArrayOf(modifiers, 0, key, 0, 0, 0, 0, 0)

    /** 全キーを離した状態 */
    fun releaseReport(): ByteArray = ByteArray(8)
}
