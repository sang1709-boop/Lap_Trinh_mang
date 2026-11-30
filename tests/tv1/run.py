"""TV1 integration check. Run on a Windows desktop after Maven has restored the POM dependencies."""
import os
import shutil
import socket
import subprocess as sp
import sys
import tempfile
import time
from pathlib import Path
sys.dont_write_bytecode = True
from mail_sink import start

ROOT = Path(__file__).resolve().parents[2]
MYSQL = Path(os.environ.get("MYSQL_BIN", "C:/Program Files/MySQL/MySQL Server 8.0/bin"))
JDK = Path(os.environ["JAVA_HOME"]) / "bin"
OPENSSL = os.environ.get("OPENSSL", shutil.which("openssl") or "C:/Program Files/Git/usr/bin/openssl.exe")
M2 = Path(os.environ.get("M2_REPO", Path.home() / ".m2/repository"))
JARS = [
    "com/google/code/gson/gson/2.9.1/gson-2.9.1.jar",
    "com/mysql/mysql-connector-j/8.4.0/mysql-connector-j-8.4.0.jar",
    "org/mindrot/jbcrypt/0.4/jbcrypt-0.4.jar",
    "com/sun/mail/jakarta.mail/2.0.1/jakarta.mail-2.0.1.jar",
    "com/sun/activation/jakarta.activation/2.0.1/jakarta.activation-2.0.1.jar",
]

def run(folder):
    classes = folder / "classes"
    classes.mkdir()
    jars = [M2 / path for path in JARS]
    for jar in jars:
        if not jar.is_file():
            raise SystemExit(f"Thiếu {jar.name}. Chạy mvn package tại thư mục gốc.")
    cp = os.pathsep.join(map(str, [classes, *jars]))
    sources = [str(p.relative_to(ROOT)) for module in ("shared", "server", "client")
               for p in (ROOT / module / "src/main/java").rglob("*.java")]
    sources.extend(["tests/tv1/Smoke.java", "tests/tv1/SwingCheck.java"])
    sp.run([JDK / "javac.exe", "--release", "17", "-encoding", "UTF-8", "-cp", cp,
            "-d", classes, *sources], cwd=ROOT, check=True)
    data = folder / "data"
    with socket.socket() as probe:
        probe.bind(("127.0.0.1", 0))
        port = probe.getsockname()[1]
    daemon = [MYSQL / "mysqld.exe", "--no-defaults", f"--basedir={MYSQL.parent}", f"--datadir={data}"]
    sp.run([*daemon, "--initialize-insecure"], cwd=folder, check=True, timeout=120)
    mysql = sp.Popen([*daemon, "--bind-address=127.0.0.1", "--mysqlx=OFF", f"--port={port}",
                      "--console"], cwd=folder)
    cli = [MYSQL / "mysql.exe", "--no-defaults", "--protocol=tcp", "-h127.0.0.1",
           f"-P{port}", "-uroot", "--connect-timeout=1", "--default-character-set=utf8mb4"]
    sink = None
    verified = False
    try:
        for _ in range(25):
            if mysql.poll() is not None:
                raise RuntimeError("MySQL thử nghiệm đã dừng.")
            result = sp.run([*cli, "-BN", "-e", "SELECT @@datadir"], capture_output=True)
            if result.returncode == 0 and Path(os.fsdecode(result.stdout.strip())).resolve() == data.resolve():
                verified = True
                break
            time.sleep(0.4)
        if not verified:
            raise RuntimeError("Không xác minh được thư mục dữ liệu tạm của MySQL.")
        for script in ("database/ktd_task_hub.sql", "database/migrations/014_audit_append_only.sql"):
            sp.run(cli, input=(ROOT / script).read_bytes(), check=True)
        sink = start(folder, OPENSSL, JDK / "keytool.exe")
        env = {k:v for k,v in os.environ.items() if not k.startswith(("KTD_SMTP_", "KTD_MAIL_"))}
        env.update(TEST_MAILBOX=str(folder), TEST_CLASSES=str(classes), KTD_SMTP_HOST="localhost",
                   KTD_SMTP_PORT=str(sink.server_address[1]), KTD_MAIL_FROM="qa@example.invalid")
        sp.run([JDK / "java.exe", f"-Djavax.net.ssl.trustStore={folder / 'test.p12'}",
                "-Djavax.net.ssl.trustStorePassword=testOnly", "-cp", cp, "vn.ktd.taskhub.server.Smoke",
                str(port)], cwd=folder, env=env, timeout=120, check=True)
    finally:
        if sink:
            sink.shutdown()
            sink.server_close()
        if verified and mysql.poll() is None:
            sp.run([*cli, "-e", "SHUTDOWN"], capture_output=True)
        if mysql.poll() is None:
            try:
                mysql.wait(8)
            except sp.TimeoutExpired:
                mysql.terminate()
                mysql.wait(10)

if __name__ == "__main__":
    with tempfile.TemporaryDirectory(prefix="ktd-tv1-qa-") as folder:
        run(Path(folder))
