import subprocess


COMMAND_TIMEOUT = 10


def run_command(args, *, script=None):
    return subprocess.run(args, input=script, check=True, capture_output=True, text=True, timeout=COMMAND_TIMEOUT)
