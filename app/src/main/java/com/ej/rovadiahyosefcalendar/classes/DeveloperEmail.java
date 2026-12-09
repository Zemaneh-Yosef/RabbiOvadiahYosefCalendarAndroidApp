package com.ej.rovadiahyosefcalendar.classes;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import com.ej.rovadiahyosefcalendar.R;

/** An email to the developers, in the user's email app: "Contact the developer", and sharing a log or a crash. */
public final class DeveloperEmail {
    private static final String TO = "elyahujacobi@gmail.com";
    private static final String CC = "neimmaor@gmail.com";
    public static final String SUBJECT = "Zemaneh Yosef (Android)";

    private DeveloperEmail() {}

    /** Opens the user's email app on a new email to the developers with this subject and body; a toast when there is none. */
    public static void compose(Context context, String subject, String body) {
        Intent email = new Intent(Intent.ACTION_SENDTO)
                .setData(Uri.parse("mailto:"))
                .putExtra(Intent.EXTRA_EMAIL, new String[]{TO})
                .putExtra(Intent.EXTRA_CC, new String[]{CC})
                .putExtra(Intent.EXTRA_SUBJECT, subject)
                .putExtra(Intent.EXTRA_TEXT, body);
        if (email.resolveActivity(context.getPackageManager()) != null) {
            context.startActivity(email);
        } else {
            Toast.makeText(context, R.string.No_email_app_error, Toast.LENGTH_SHORT).show();
        }
    }
}
