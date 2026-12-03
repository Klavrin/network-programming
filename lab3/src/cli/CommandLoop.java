package cli;

import chat.Chat;
import chat.ChatView;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Reads what the user types, one line at a time, and calls the chat.
 *     text              general channel
 *     /msg name text    private message
 *     /users            who is online
 *     /quit             leave (Ctrl-D does the same)
 * To add a command: add one "else if" in handleLine.
 */
public class CommandLoop {
    private final Chat chat;
    private final ChatView view;

    public CommandLoop(Chat chat, ChatView view) {
        this.chat = chat;
        this.view = view;
    }

    /** Returns when the user quits; the caller then leaves the chat. */
    public void run() {
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        try {
            String line = in.readLine();
            while (line != null) { // null = Ctrl-D (end of input)
                if (!handleLine(line.trim())) {
                    return;
                }
                line = in.readLine();
            }
        } catch (IOException e) {
            // the keyboard is gone: same as /quit
        }
    }

    /** Returns false when the program should end. */
    private boolean handleLine(String line) {
        if (line.isEmpty()) {
            return true;
        }
        if (line.equals("/quit")) {
            return false;
        } else if (line.equals("/users")) {
            chat.showUsers();
        } else if (line.startsWith("/msg ")) {
            privateMessage(line);
        } else if (line.startsWith("/")) {
            view.show("* unknown command. Use: text, /msg name text, /users, /quit");
        } else {
            chat.sendGeneral(line);
        }
        return true;
    }

    private void privateMessage(String line) {
        String[] parts = line.split("\\s+", 3); // "/msg", name, rest of the line
        if (parts.length < 3) {
            view.show("* usage: /msg name text");
            return;
        }
        chat.sendPrivate(parts[1], parts[2]);
    }
}
