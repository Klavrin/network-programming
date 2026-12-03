package cli;

import chat.ChatView;

/** Shows chat lines on the console. Called from several threads; println is synchronized, so lines never mix. */
public class ConsoleView implements ChatView {
    @Override
    public void show(String line) {
        System.out.println(line);
    }
}
