"""Run the Swing server and client against a separate, persistent local demo database."""
import msvcrt
import os
from pathlib import Path
import secrets
import shutil
import socket
import subprocess as sp
import time

ROOT = Path(__file__).resolve().parents[1]
DEMO = ROOT / ".taskhub-demo"
MYSQL = Path(os.environ.get("MYSQL_BIN", "C:/Program Files/MySQL/MySQL Server 8.0/bin"))
DATA = DEMO / "data"
HOST = "127.0.0.1"
HIDDEN = sp.CREATE_NO_WINDOW


def start():
    env = os.environ.copy()
    if not env.get("KTD_TLS_PASSWORD"):
        for line in (ROOT / ".env").read_text(encoding="utf-8-sig").splitlines():
            if line.startswith("KTD_TLS_PASSWORD="):
                env["KTD_TLS_PASSWORD"] = line.partition("=")[2]
    if not env.get("KTD_TLS_PASSWORD") or not (ROOT / "cert/server.p12").is_file():
        raise RuntimeError("Prepare the TLS certificate as described in README.md.")
    env["KTD_SERVER_CERT"] = str(ROOT / "cert/server.pem")
    with socket.socket() as probe:
        probe.bind((HOST, 5050))
    with socket.socket() as probe:
        probe.bind((HOST, 0))
        port = probe.getsockname()[1]

    key = DEMO / "db.key"
    if not key.exists():
        with key.open("x", encoding="ascii") as f:
            f.write(secrets.token_hex(32))
    password = key.read_text(encoding="ascii").strip()
    daemon = [MYSQL / "mysqld.exe", "--no-defaults", f"--basedir={MYSQL.parent}", f"--datadir={DATA}"]
    if not DATA.exists():
        sp.run([*daemon, "--initialize-insecure"], cwd=DEMO, creationflags=HIDDEN, check=True)
    # Set the private instance's root password before it starts accepting connections.
    init = DEMO / "bootstrap.sql"
    ready = DEMO / "initialized"
    if not ready.exists():
        init.write_text(f"ALTER USER 'root'@'localhost' IDENTIFIED BY '{password}';\n", encoding="ascii")
        daemon.append(f"--init-file={init}")
    with (DEMO / "mysql.log").open("ab") as log:
        mysql = sp.Popen([*daemon, f"--port={port}", f"--bind-address={HOST}", "--mysqlx=OFF", "--console"],
                         cwd=DEMO, creationflags=HIDDEN, stdout=log, stderr=log)
    db_env = dict(os.environ, MYSQL_PWD=password)
    cli = [MYSQL / "mysql.exe", "--no-defaults", "--protocol=tcp", f"--host={HOST}", f"--port={port}",
           "--user=root", "--batch", "--skip-column-names", "--default-character-set=utf8mb4"]

    def sql(statement):
        return sp.run(cli, input=statement, env=db_env, creationflags=HIDDEN, capture_output=True, check=True)

    verified = False
    server = None
    try:
        for _ in range(80):
            if mysql.poll() is not None:
                raise RuntimeError("MySQL failed to start. See .taskhub-demo/mysql.log.")
            result = sp.run([*cli, "-e", "SELECT @@datadir"], env=db_env, capture_output=True, creationflags=HIDDEN)
            if result.returncode == 0:
                verified = Path(os.fsdecode(result.stdout.strip())).resolve() == DATA.resolve()
                break
            time.sleep(0.25)
        if not verified:
            raise RuntimeError("Could not verify the demo database directory.")
        if init.exists():
            init.unlink()
        if not ready.exists():
            for file in ["database/ktd_task_hub.sql", "database/migrations/014_audit_append_only.sql",
                         "database/migrations/015_tv4_notifications.sql"]:
                sql((ROOT / file).read_bytes())
            app_password = secrets.token_hex(32)
            (DEMO / "app.key").write_text(app_password, encoding="ascii")
            sql(f"CREATE USER 'taskhub'@'localhost' IDENTIFIED BY '{app_password}'; GRANT SELECT, INSERT, UPDATE, DELETE, EXECUTE ON ktd_task_hub.* TO 'taskhub'@'localhost';".encode())
            sql(b"""USE ktd_task_hub;
                INSERT INTO users(student_id,full_name,email,birth_date,password_hash) VALUES
                ('TV40001','Truong nhom','leader@example.invalid','2000-01-01','$2a$10$lVRMZd70Gp3nKqpoZ65yqOphbvLFhYmLkZMdH9g9RSx7q7fyCB0/O'),
                ('TV40002','Thanh vien','member@example.invalid','2000-01-02','$2a$10$cSOncAKsfiu8CqPROv1bo.VMS/XSsudKPxYsHf2PMekoqAdFTScb6');
                SET @tv4_leader='TV40001', @tv4_member='TV40002';
                """ + (ROOT / "database/seed_demo.sql").read_bytes())
            ready.touch()
        env["KTD_DB_PASSWORD"] = (DEMO / "app.key").read_text(encoding="ascii").strip()
        config = DEMO / "server.properties"
        config.write_text(f"server.host={HOST}\nserver.port=5050\ndb.user=taskhub\ndb.url=jdbc:mysql://{HOST}:{port}/ktd_task_hub?connectTimeout=5000&socketTimeout=10000\n", encoding="ascii")
        java = shutil.which("java")
        cp = "server/target/classes;shared/target/classes;server/target/dependency/*"
        with (DEMO / "server.log").open("w", encoding="utf-8") as log:
            server = sp.Popen([java, "-cp", cp, "vn.ktd.taskhub.server.ServerMain", "--login", config],
                              cwd=ROOT, env=env, stdout=log, stderr=log, creationflags=HIDDEN)
        client_cp = "client/target/classes;shared/target/classes;client/target/dependency/*"
        for _ in range(60):
            if server.poll() is not None:
                raise RuntimeError("Server failed to start. See .taskhub-demo/server.log.")
            if "Listening TCP" in (DEMO / "server.log").read_text(errors="replace"):
                break
            time.sleep(0.25)
        sp.run([java, "-cp", client_cp, "vn.ktd.taskhub.client.ClientMain"], cwd=ROOT,
               env=env, creationflags=HIDDEN, timeout=15, check=True)
        sp.Popen([java, "-cp", client_cp, "vn.ktd.taskhub.client.AccountDesktop"],
                 cwd=ROOT, creationflags=HIDDEN)
        server.wait()
    finally:
        if server is not None and server.poll() is None:
            server.terminate()
            server.wait()
        if mysql.poll() is None:
            if verified:
                sql(b"SHUTDOWN;")
            else:
                mysql.terminate()
            mysql.wait(timeout=30)


if __name__ == "__main__":
    DEMO.mkdir(exist_ok=True)
    with (DEMO / "run.lock").open("a+b") as lock:
        lock.seek(0)
        msvcrt.locking(lock.fileno(), msvcrt.LK_NBLCK, 1)
        start()
