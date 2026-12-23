package main

import (
	"fmt"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"testing"
	"time"
)

func TestBridge(t *testing.T) {
	d := t.TempDir()
	if !tailIP("100.72.1.3") || tailIP("192.168.1.12") || tailIP("100.128.0.1") {
		t.Fatal("tailnet range")
	}
	atomicWrite(d, "cars", []byte("#title\nSport|test||title=Demo\nBike|test\nBike|../bad"))
	cars, models, e := catalog(filepath.Join(d, "cars"))
	if e != nil || len(cars) != 1 || cars[0].Title != "Demo" {
		t.Fatal(cars, e)
	}
	s := server{root: d, peer: "100.72.1.3", token: "test", cars: cars, models: models}
	request := func(token, peer, act, model string) int {
		w := httptest.NewRecorder()
		r := httptest.NewRequest("POST", "/v1/command", strings.NewReader(fmt.Sprintf(`{"ID":"000000000000000000000000","Action":"%s","Model":"%s","Session":"session"}`, act, model)))
		r.Header.Set("Authorization", "Bearer "+token)
		r.RemoteAddr = peer + ":1234"
		s.ServeHTTP(w, r)
		return w.Code
	}
	if request("no", s.peer, "spawn", "test") != 403 || request(s.token, "100.80.1.3", "spawn", "test") != 403 {
		t.Fatal("Auth")
	}
	if request(s.token, s.peer, "spawn", "test") != 409 {
		t.Fatal("offline")
	}
	atomicWrite(d, "status", []byte("1 session LIZE 0.9.1-alpha 1 spawn"))
	if request(s.token, s.peer, "heal", "") != 409 || request(s.token, s.peer, "shell", "") != 400 || request(s.token, s.peer, "spawn", "bad") != 400 {
		t.Fatal("allowlist")
	}
	go func() {
		for n := 0; n < 100; n++ {
			if b, e := os.ReadFile(filepath.Join(d, "request")); e == nil && strings.HasSuffix(string(b), " spawn test\n") {
				atomicWrite(d, "ack", []byte("000000000000000000000000 queued"))
				return
			}
			time.Sleep(10 * time.Millisecond)
		}
	}()
	if request(s.token, s.peer, "spawn", "test") != 200 || request(s.token, s.peer, "spawn", "test") != 429 {
		t.Fatal("ack/cooldown")
	}
	s.last = time.Time{}
	if request(s.token, s.peer, "spawn", "test") != 409 {
		t.Fatal("duplicate")
	}
}
func TestRotation(t *testing.T) {
	d := t.TempDir()
	_, _, a, e := privateConfig(d, "100.72.1.3", "100.79.1.1", false)
	if e != nil {
		t.Fatal(e)
	}
	_, _, b, e := privateConfig(d, "100.72.1.3", "100.79.1.1", false)
	if e != nil || a != b {
		t.Fatal("persistence")
	}
	_, _, c, e := privateConfig(d, "100.72.1.3", "100.79.1.1", true)
	if e != nil || a == c {
		t.Fatal("reset")
	}
}
