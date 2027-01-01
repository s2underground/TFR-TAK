package com.atakmap.android.tfr.plugin.swing;

import java.awt.Component;

import javax.swing.JOptionPane;

/** Asks for a line of text; waits for the answer. The UI thread only. */
public interface TextPrompt {

    /** What was typed, or null if it was called off. */
    String ask(Component over, String question, String text);

    /** A plain dialog with the text filled in. */
    TextPrompt DIALOG = new TextPrompt() {
        @Override
        public String ask(Component over, String question, String text) {
            Object typed = JOptionPane.showInputDialog(over, question, "TFR-TAK",
                    JOptionPane.PLAIN_MESSAGE, null, null, text);
            return typed == null ? null : typed.toString();
        }
    };
}
