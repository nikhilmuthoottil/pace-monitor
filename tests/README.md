# Tests

Plain JVM tests that run the real app logic (`Analyzer`, `Coach`, `Settings`) on recordings. A small stub stands in for Android's `SharedPreferences`.

```
SRC=../app/src/main/java/coach/pace
javac -d cls java/stub/android/content/SharedPreferences.java $SRC/Settings.java $SRC/Analyzer.java $SRC/Coach.java java/*.java
PACE_DATA=/path/to/testdata java -cp cls AppTest        # calm check at normal speed
PACE_DATA=/path/to/testdata java -cp cls AppTest slow   # calm check read slowly
PACE_DATA=/path/to/testdata java -cp cls CalTest        # calm check save logic
```

Form sender (no recordings needed; uses made up form ids and a local test server, never a real form):

```
javac -d cls java/stub/android/content/SharedPreferences.java $SRC/Sender.java $SRC/Coach.java $SRC/Analyzer.java $SRC/Settings.java java/coach/pace/SenderTest.java
java -cp cls coach.pace.SenderTest
```

The recordings (about 250 MB) are not stored here. They are built from public speech samples (LibriSpeech clips from librosa/data and the JFK sample) with simulated room echo, room noise and an interviewer on laptop speakers. See `python/` for the generators.

Last results (version 5.1): with the true word count of the calm check passage, every check passed for both a normal and a slow calm check. No cues while only the interviewer talks, no wrong slow down buzzes, and over half of the nervous speed ups caught. Known limit: an interviewer with a voice very like yours, on a loud laptop, can trigger one "take a breath" hint at most every 3 minutes.
