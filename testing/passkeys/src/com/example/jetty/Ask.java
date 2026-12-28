package com.example.jetty;

import android.app.Activity;
import android.credentials.CreateCredentialException;
import android.credentials.CreateCredentialRequest;
import android.credentials.CreateCredentialResponse;
import android.credentials.CredentialManager;
import android.credentials.CredentialOption;
import android.credentials.GetCredentialException;
import android.credentials.GetCredentialRequest;
import android.credentials.GetCredentialResponse;
import android.os.Bundle;
import android.os.OutcomeReceiver;
import android.widget.TextView;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.Executors;
import org.json.JSONObject;

/**
 * `am start ... --es do create|get --es rp pier.example.com [--es kind any] [--es origin https://...] [--ez hash true]`: asks Android for a passkey and
 * shows what the server makes of the answer. With an origin it says that it is a browser. With hash it gives a hash of its own, as only a browser may.
 */
public class Ask extends Activity {
    private static final String P = "androidx.credentials.";
    private static final String TYPE = P + "TYPE_PUBLIC_KEY_CREDENTIAL";
    private TextView text;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        text = new TextView(this);
        text.setTextSize(20);
        text.setPadding(48, 300, 48, 48);
        text.setText("Busy");
        setContentView(text);
        if (state == null) Executors.newSingleThreadExecutor().execute(this::ask);
    }

    private void show(String what) {
        runOnUiThread(() -> text.setText(what));
    }

    private static String post(String path, String body) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL("http://localhost:8791" + path).openConnection();
        connection.setDoOutput(true);
        connection.getOutputStream().write(body.getBytes(StandardCharsets.UTF_8));
        try (InputStream in = connection.getResponseCode() == 200 ? connection.getInputStream() : connection.getErrorStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private void ask() {
        try {
            boolean create = "create".equals(getIntent().getStringExtra("do"));
            String kind = getIntent().getStringExtra("kind");
            String origin = getIntent().getStringExtra("origin");
            JSONObject wish = new JSONObject().put("rp", getIntent().getStringExtra("rp")).put("user", "ana.harbour@example.com").put("kind", kind == null ? "any" : kind);
            Bundle data = new Bundle();
            data.putString(P + "BUNDLE_KEY_REQUEST_JSON", post(create ? "/create" : "/get", wish.toString()));
            if (getIntent().getBooleanExtra("hash", false)) data.putByteArray(P + "BUNDLE_KEY_CLIENT_DATA_HASH", MessageDigest.getInstance("SHA-256").digest(new byte[1]));
            runOnUiThread(() -> {
                if (create) create(data, origin);
                else get(data, origin);
            });
        } catch (Exception e) {
            show("Broken: " + e);
        }
    }

    private void create(Bundle data, String origin) {
        data.putString(P + "BUNDLE_KEY_SUBTYPE", P + "BUNDLE_VALUE_SUBTYPE_CREATE_PUBLIC_KEY_CREDENTIAL_REQUEST");
        Bundle display = new Bundle();
        display.putCharSequence(P + "BUNDLE_KEY_USER_ID", "ana.harbour@example.com");
        data.putBundle(P + "BUNDLE_KEY_REQUEST_DISPLAY_INFO", display);
        CreateCredentialRequest.Builder request = new CreateCredentialRequest.Builder(TYPE, data, data);
        if (origin != null) request.setOrigin(origin);
        getSystemService(CredentialManager.class).createCredential(this, request.build(), null, getMainExecutor(), new OutcomeReceiver<CreateCredentialResponse, CreateCredentialException>() {
            @Override
            public void onResult(CreateCredentialResponse answer) {
                check("/created", answer.getData().getString(P + "BUNDLE_KEY_REGISTRATION_RESPONSE_JSON"));
            }

            @Override
            public void onError(CreateCredentialException e) {
                show("Error: " + e.getType());
            }
        });
    }

    private void get(Bundle data, String origin) {
        data.putString(P + "BUNDLE_KEY_SUBTYPE", P + "BUNDLE_VALUE_SUBTYPE_GET_PUBLIC_KEY_CREDENTIAL_OPTION");
        GetCredentialRequest.Builder request = new GetCredentialRequest.Builder(new Bundle()).addCredentialOption(new CredentialOption.Builder(TYPE, data, data).build());
        if (origin != null) request.setOrigin(origin);
        getSystemService(CredentialManager.class).getCredential(this, request.build(), null, getMainExecutor(), new OutcomeReceiver<GetCredentialResponse, GetCredentialException>() {
            @Override
            public void onResult(GetCredentialResponse answer) {
                check("/got", answer.getCredential().getData().getString(P + "BUNDLE_KEY_AUTHENTICATION_RESPONSE_JSON"));
            }

            @Override
            public void onError(GetCredentialException e) {
                show("Error: " + e.getType());
            }
        });
    }

    private void check(String path, String answer) {
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                show(post(path, answer));
            } catch (Exception e) {
                show("Broken: " + e);
            }
        });
    }
}
