package app.miralauncher.ui

import android.annotation.SuppressLint
import android.content.Context
import android.view.View
import android.widget.EditText

/**
 * Where something is typed. Nothing here is for the app that fills in passwords, so Android must not hand it a copy of the whole screen each
 * time that one of these opens, which also takes a while. Newer versions of Android do so even for what is marked as unimportant.
 */
@SuppressLint("AppCompatCustomView", "ViewConstructor")
open class TextField(c: Context) : EditText(c) {
    override fun getAutofillType() = View.AUTOFILL_TYPE_NONE
}
