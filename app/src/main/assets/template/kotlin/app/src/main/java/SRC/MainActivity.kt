package __PKG__

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = TextView(this).apply {
            text = "Hello World"
            textSize = 24f
            gravity = Gravity.CENTER
        }
        setContentView(text)
    }
}
