package patterns;

import java.util.ArrayDeque;
import java.util.Deque;

public final class CommandExample {
    interface Command {
        void execute();
        void undo();
    }

    static final class Document {
        private final StringBuilder text = new StringBuilder();

        void append(String value) {
            text.append(value);
        }

        void removeLast(int length) {
            text.setLength(text.length() - length);
        }

        public String toString() {
            return text.toString();
        }
    }

    record AppendText(Document document, String value) implements Command {
        public void execute() {
            document.append(value);
        }

        public void undo() {
            document.removeLast(value.length());
        }
    }

    static final class Editor {
        private final Deque<Command> history = new ArrayDeque<>();

        void run(Command command) {
            command.execute();
            history.push(command);
        }

        void undoLast() {
            if (!history.isEmpty()) {
                history.peek().undo();
                history.pop();
            }
        }
    }

    public static void main(String[] args) {
        var document = new Document();
        var editor = new Editor();
        editor.run(new AppendText(document, "Hello"));
        editor.run(new AppendText(document, " world"));
        System.out.println(document);
        editor.undoLast();
        System.out.println(document);
    }
}
