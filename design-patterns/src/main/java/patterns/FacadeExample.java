package patterns;

public final class FacadeExample {
    static final class Projector {
        void start() {
            System.out.println("Projector ready");
        }
    }

    static final class SoundSystem {
        void selectMovieInput() {
            System.out.println("Movie audio ready");
        }
    }

    static final class Player {
        void play(String title) {
            System.out.println("Playing " + title);
        }
    }

    record HomeTheatre(Projector projector, SoundSystem sound, Player player) {
        void watchMovie(String title) {
            projector.start();
            sound.selectMovieInput();
            player.play(title);
        }
    }

    public static void main(String[] args) {
        var theatre = new HomeTheatre(new Projector(), new SoundSystem(), new Player());
        theatre.watchMovie("A Night at the Cinema");
    }
}
