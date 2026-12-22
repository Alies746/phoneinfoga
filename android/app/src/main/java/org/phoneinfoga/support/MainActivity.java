package org.phoneinfoga.support;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

public class MainActivity extends Activity {
    private static final String PREFERENCES = "support_settings";
    private EditText serverInput;
    private EditText codeInput;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        int padding = dp(24);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(padding, padding, padding, padding);

        TextView title = new TextView(this);
        title.setText("Remote screen sharing");
        title.setTextColor(Color.rgb(24, 34, 53));
        title.setTextSize(26);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        content.addView(title, matchWrap());

        TextView intro = new TextView(this);
        intro.setText("View-only support. The app cannot control your phone or access files and passwords.");
        intro.setTextSize(16);
        intro.setTextColor(Color.rgb(85, 96, 115));
        intro.setPadding(0, dp(12), 0, dp(24));
        content.addView(intro, matchWrap());

        TextView serverLabel = label("Secure support server (HTTPS)");
        content.addView(serverLabel, matchWrap());
        serverInput = new EditText(this);
        serverInput.setSingleLine(true);
        serverInput.setHint("https://support.example.com");
        serverInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        serverInput.setText(getPreferences(MODE_PRIVATE).getString("server", ""));
        content.addView(serverInput, matchWrap());

        Button shareButton = button("Share my screen");
        shareButton.setOnClickListener(view -> openSession(null));
        LinearLayout.LayoutParams shareParams = matchWrap();
        shareParams.topMargin = dp(16);
        content.addView(shareButton, shareParams);

        TextView joinLabel = label("Join an existing session");
        LinearLayout.LayoutParams joinLabelParams = matchWrap();
        joinLabelParams.topMargin = dp(28);
        content.addView(joinLabel, joinLabelParams);

        codeInput = new EditText(this);
        codeInput.setSingleLine(true);
        codeInput.setHint("Session code");
        codeInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        content.addView(codeInput, matchWrap());

        Button joinButton = button("View shared screen");
        joinButton.setOnClickListener(view -> openSession(codeInput.getText().toString().trim()));
        LinearLayout.LayoutParams joinParams = matchWrap();
        joinParams.topMargin = dp(8);
        content.addView(joinButton, joinParams);

        TextView privacy = new TextView(this);
        privacy.setText("Screen sharing starts only after you choose a screen and approve Android's system prompt in your browser. Stop sharing at any time.");
        privacy.setTextSize(14);
        privacy.setTextColor(Color.rgb(85, 96, 115));
        privacy.setPadding(0, dp(28), 0, 0);
        content.addView(privacy, matchWrap());

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Color.WHITE);
        scroll.addView(content);
        setContentView(scroll);
    }

    private void openSession(String code) {
        Uri server = Uri.parse(serverInput.getText().toString().trim());
        String scheme = server.getScheme();
        String host = server.getHost();
        if (!"https".equalsIgnoreCase(scheme)
                || host == null
                || server.getUserInfo() != null
                || (server.getPath() != null && !server.getPath().isEmpty() && !"/".equals(server.getPath()))
                || server.getQuery() != null
                || server.getFragment() != null) {
            serverInput.setError("Enter the HTTPS origin only, for example https://support.example.com.");
            return;
        }

        if (code != null && !code.matches("[A-Za-z0-9]{6,32}")) {
            codeInput.setError("Enter a valid session code.");
            return;
        }

        String base = scheme.toLowerCase(Locale.ROOT) + "://" + server.getAuthority();
        String route = code == null ? "/#/support" : "/#/support/" + code.toLowerCase(Locale.ROOT);
        String url = base + route;

        getPreferences(MODE_PRIVATE).edit().putString("server", server.toString()).apply();
        Intent browser = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        if (browser.resolveActivity(getPackageManager()) == null) {
            Toast.makeText(this, "No browser is available to open the support session.", Toast.LENGTH_LONG).show();
            return;
        }

        String explanation = code == null
                ? "The support page will ask for your consent and let you choose what to share."
                : "You will only view the screen shared by the session owner.";
        new AlertDialog.Builder(this)
                .setTitle("Open secure support session?")
                .setMessage(explanation)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Continue", (dialog, which) -> startActivity(browser))
                .show();
    }

    private TextView label(String text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextColor(Color.rgb(24, 34, 53));
        view.setTextSize(16);
        view.setTypeface(null, android.graphics.Typeface.BOLD);
        return view;
    }

    private Button button(String text) {
        Button view = new Button(this);
        view.setText(text);
        return view;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
