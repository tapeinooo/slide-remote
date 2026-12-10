# 縮小（R8）の設定。com.example.slideremote をアプリのパッケージ名に置き換える。
# 設定に名前で保存している列挙型の名前は残す
-keepclassmembers enum com.example.slideremote.** { *; }
# スタックトレースを読みやすく
-keepattributes SourceFile,LineNumberTable
