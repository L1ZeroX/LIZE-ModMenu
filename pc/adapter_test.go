package main

import (
	"bytes"
	"crypto/sha256"
	"crypto/tls"
	"crypto/x509"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"net/http/httptest"
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"testing"
	"time"
)

// The C++ fixture uses the production channel and Kerosene ABI with a fake game.
func TestAdapter(t *testing.T) {
	exe := os.Getenv("LIZE_TEST_ADAPTER")
	if exe == "" {
		t.Skip("Build tests/adapter.cpp and set LIZE_TEST_ADAPTER first")
	}
	d := t.TempDir()
	root := filepath.Join(d, "LIZE", "bridge-v1")
	if err := os.MkdirAll(root, 0700); err != nil {
		t.Fatal(err)
	}
	cmd := exec.Command(exe, "--mock-bridge")
	cmd.Env = append(os.Environ(), "LOCALAPPDATA="+d, "LIZE_TEST_ONLY=1")
	if err := atomicWrite(root, "online", []byte("1")); err != nil {
		t.Fatal(err)
	}
	if err := cmd.Start(); err != nil {
		t.Fatal(err)
	}
	defer func() {
		if cmd.ProcessState == nil {
			cmd.Process.Kill()
			cmd.Wait()
		}
	}()
	c, cert, pair, e := privateConfig(root, "127.0.0.1", "127.0.0.1", false)
	if e != nil {
		t.Fatal(e)
	}
	x, e := x509.ParseCertificate(cert.Certificate[0])
	if e != nil {
		t.Fatal(e)
	}
	if fmt.Sprintf("%x", sha256.Sum256(x.Raw)) != strings.Split(pair, "|")[2] {
		t.Fatal("pin")
	}
	trust := x509.NewCertPool()
	trust.AddCert(x)
	client := &http.Client{Timeout: 7 * time.Second, Transport: &http.Transport{TLSClientConfig: &tls.Config{RootCAs: trust}}}
	s := server{root: root, token: c.Token, peer: c.Peer, models: map[string]bool{"buffalo": true}}
	srv := httptest.NewUnstartedServer(&s)
	srv.TLS = &tls.Config{Certificates: []tls.Certificate{cert}}
	srv.StartTLS()
	defer srv.Close()
	var state status
	for i := 0; i < 50; i++ {
		req, _ := http.NewRequest("GET", srv.URL+"/v1/status", nil)
		req.Header.Set("Authorization", "Bearer "+c.Token)
		r, e := client.Do(req)
		if e != nil {
			t.Fatal(e)
		}
		err := json.NewDecoder(r.Body).Decode(&state)
		r.Body.Close()
		if err != nil {
			t.Fatal(err)
		}
		if state.Ready {
			break
		}
		time.Sleep(50 * time.Millisecond)
	}
	if !state.Ready || state.Mode != "Kerosene" {
		t.Fatal("missing heartbeat", state)
	}
	b, _ := json.Marshal(map[string]string{"Action": "spawn", "Model": "buffalo", "Session": state.Session, "ID": random(12)})
	req, _ := http.NewRequest("POST", srv.URL+"/v1/command", bytes.NewReader(b))
	req.Header.Set("Authorization", "Bearer "+c.Token)
	r, e := client.Do(req)
	if e != nil {
		t.Fatal(e)
	}
	reply, _ := io.ReadAll(r.Body)
	r.Body.Close()
	if !strings.Contains(string(reply), "queued") {
		t.Fatal(string(reply))
	}
	if err := cmd.Wait(); err != nil {
		t.Fatal(err)
	}
}
