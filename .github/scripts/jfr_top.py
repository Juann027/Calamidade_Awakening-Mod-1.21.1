"""Summarise a JFR recording's CPU samples per thread (bench.yml).

Reads `jfr print --events jdk.ExecutionSample` text on stdin and prints, for each thread named on the command line,
the methods that hold the most samples as the top frame (self) and anywhere on the stack (total).
"""
import collections
import re
import sys

threads = sys.argv[1:] or ["Server thread", "Render thread"]
self_count = {t: collections.Counter() for t in threads}
# Hot method with the first frame of this mod or Minecraft below it, to see who calls it.
callers = {t: collections.Counter() for t in threads}
total_count = {t: collections.Counter() for t in threads}
samples = collections.Counter()

thread = None
frames = []
in_stack = False


def flush():
    if thread in self_count and frames:
        samples[thread] += 1
        self_count[thread][frames[0]] += 1
        path = [f for f in frames[1:6]]
        callers[thread][frames[0] + "  <  " + "  <  ".join(path)] += 1
        for f in set(frames):
            total_count[thread][f] += 1


frame_re = re.compile(r"^\s+([\w.$<>/]+)\(.*line:")
for line in sys.stdin:
    if line.startswith("jdk.ExecutionSample"):
        flush()
        thread, frames, in_stack = None, [], False
        continue
    m = re.match(r'\s+sampledThread = "([^"]+)"', line)
    if m:
        thread = m.group(1)
        continue
    if "stackTrace = [" in line:
        in_stack = True
        continue
    if in_stack:
        m = frame_re.match(line)
        if m:
            frames.append(m.group(1))
        elif line.strip().startswith("]"):
            in_stack = False
flush()

for t in threads:
    n = samples[t]
    print(f"== {t}: {n} samples")
    if not n:
        continue
    print("-- self")
    for f, c in self_count[t].most_common(30):
        print(f"{100 * c / n:5.1f}% {f}")
    print("-- self with callers")
    for f, c in callers[t].most_common(40):
        print(f"{100 * c / n:5.1f}% {f}")
    print("-- total")
    for f, c in total_count[t].most_common(60):
        print(f"{100 * c / n:5.1f}% {f}")
