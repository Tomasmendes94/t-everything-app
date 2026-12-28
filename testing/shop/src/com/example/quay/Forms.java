package com.example.quay;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.ViewStructure;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** One form at a time, by the extra "form": login (as it is without it), pages, signup, change, code or web. */
public class Forms extends Activity {
    private LinearLayout page;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        show(getIntent());
    }

    private void show(Intent intent) {
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(48, 48, 48, 48);
        ScrollView scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        scroll.addView(page);
        setContentView(scroll);
        String form = intent.getStringExtra("form");
        if (form == null) form = "login";
        // What the page inside the app says about itself. It can say anything.
        String site = intent.getStringExtra("site");
        title("Form " + form);
        switch (form) {
            case "login":
            case "web":
                final EditText user = field("Username", View.AUTOFILL_HINT_USERNAME, false, site);
                final EditText password = field("Password", View.AUTOFILL_HINT_PASSWORD, true, site);
                button("Log in", v -> welcome(user, password));
                break;
            case "pages":
                final EditText first = field("Username", null, false, site);
                button("Next", v -> {
                    page.removeAllViews();
                    title("Hello " + first.getText());
                    EditText second = field("Password", null, true, site);
                    button("Log in", w -> welcome(first, second));
                });
                break;
            case "signup":
                final EditText name = field("E-mail", null, false, site);
                final EditText fresh = field("Choose a password", null, true, site);
                final EditText again = field("Repeat the password", null, true, site);
                button("Join", v -> {
                    if (fresh.getText().toString().equals(again.getText().toString())) welcome(name, fresh);
                    else title("The passwords are not the same");
                });
                break;
            case "change":
                final EditText now = field("Current password", null, true, site);
                final EditText next = field("New password", null, true, site);
                button("Change", v -> welcome(now, next));
                break;
            case "code":
                final EditText code = field("Verification code", null, true, site);
                button("Go", v -> welcome(code, code));
                break;
        }
    }

    private void title(String text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(20);
        page.addView(view, 0);
    }

    private void button(String text, View.OnClickListener then) {
        Button button = new Button(this);
        button.setText(text);
        button.setAllCaps(false);
        button.setOnClickListener(then);
        page.addView(button);
    }

    private void welcome(EditText a, EditText b) {
        startActivity(new Intent(this, Welcome.class).putExtra("text", "In: " + a.getText() + " / " + b.getText()));
        finish();
    }

    private EditText field(String hint, String autofill, boolean secret, String site) {
        EditText field = site == null ? new EditText(this) : new Claims(this, site);
        field.setHint(hint);
        field.setId(View.generateViewId());
        field.setSingleLine(true);
        if (autofill != null) field.setAutofillHints(autofill);
        field.setInputType(InputType.TYPE_CLASS_TEXT | (secret ? InputType.TYPE_TEXT_VARIATION_PASSWORD : InputType.TYPE_TEXT_VARIATION_NORMAL));
        page.addView(field, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        return field;
    }

    /** A field that says it is on a site. */
    private static class Claims extends EditText {
        private final String site;

        Claims(Context context, String site) {
            super(context);
            this.site = site;
        }

        @Override
        public void onProvideAutofillStructure(ViewStructure structure, int flags) {
            super.onProvideAutofillStructure(structure, flags);
            structure.setWebDomain(site);
        }
    }
}
