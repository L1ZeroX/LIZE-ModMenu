// LIZE Bridge: a single peer, a bounded command vocabulary, no shell or remote file operations.
package main

import (
	"bufio"
	"crypto/ecdsa"
	"crypto/elliptic"
	"crypto/rand"
	"crypto/sha256"
	"crypto/subtle"
	"crypto/tls"
	"crypto/x509"
	"crypto/x509/pkix"
	"encoding/hex"
	"encoding/json"
	"errors"
	"flag"
	"fmt"
	qr "github.com/skip2/go-qrcode"
	"io"
	"log"
	"math/big"
	"net"
	"net/http"
	"os"
	"os/exec"
	"path/filepath"
	"regexp"
	"strings"
	"sync"
	"time"
)

const version = "1.0.0"
const port = "18768"

var nameOK = regexp.MustCompile("^[A-Za-z0-9_-]{1,64}$")
var allowed = map[string]bool{"spawn": true, "repair": true, "wash": true, "heal": true, "clear": true, "waypoint": true, "open": true, "close": true}

type car struct{ Model, Category, Title string }
type status struct {
	Protocol                       int
	Bridge, Mode, Version, Session string
	Ready                          bool
	Caps                           []string
}
type server struct {
	root, token, peer string
	cars              []car
	models            map[string]bool
	lock              sync.Mutex
	last              time.Time
	ids               map[string]time.Time
}
type secret struct{ Addr, Peer, Key, Cert, Token string }

func random(n int) string {
	b := make([]byte, n)
	if _, err := rand.Read(b); err != nil {
		panic(err)
	}
	return hex.EncodeToString(b)
}
func tailIP(s string) bool {
	ip := net.ParseIP(s).To4()
	return ip != nil && ip.String() == s && ip[0] == 100 && ip[1] >= 64 && ip[1] <= 127
}
func privateConfig(root, addr, peer string, reset bool) (secret, tls.Certificate, string, error) {
	var v secret
	var cert tls.Certificate
	file := filepath.Join(root, "identity.json")
	raw, err := os.ReadFile(file)
	if err == nil && !reset {
		if json.Unmarshal(raw, &v) != nil || v.Addr != addr || v.Peer != peer || len(v.Token) != 64 {
			return v, cert, "", errors.New("pairing changed: restart with -reset to revoke the old key")
		}
	} else {
		if err != nil && !os.IsNotExist(err) {
			return v, cert, "", err
		}
		k, e := ecdsa.GenerateKey(elliptic.P256(), rand.Reader)
		if e != nil {
			return v, cert, "", e
		}
		tmpl := x509.Certificate{SerialNumber: new(big.Int).SetBytes([]byte(random(8))), Subject: pkix.Name{CommonName: "LIZE Bridge"},
			IPAddresses: []net.IP{net.ParseIP(addr)}, NotBefore: time.Now().Add(-time.Hour), NotAfter: time.Now().AddDate(3, 0, 0),
			KeyUsage: x509.KeyUsageDigitalSignature, ExtKeyUsage: []x509.ExtKeyUsage{x509.ExtKeyUsageServerAuth}}
		der, e := x509.CreateCertificate(rand.Reader, &tmpl, &tmpl, &k.PublicKey, k)
		if e != nil {
			return v, cert, "", e
		}
		key, e := x509.MarshalECPrivateKey(k)
		if e != nil {
			return v, cert, "", e
		}
		v = secret{addr, peer, hex.EncodeToString(key), hex.EncodeToString(der), random(32)}
		data, _ := json.Marshal(v)
		if e = atomicWrite(root, "identity.json", data); e != nil {
			return v, cert, "", e
		}
	}
	der, err := hex.DecodeString(v.Cert)
	if err != nil {
		return v, cert, "", err
	}
	key, err := hex.DecodeString(v.Key)
	if err != nil {
		return v, cert, "", err
	}
	k, err := x509.ParseECPrivateKey(key)
	if err != nil {
		return v, cert, "", err
	}
	cert = tls.Certificate{Certificate: [][]byte{der}, PrivateKey: k}
	pin := sha256.Sum256(der)
	return v, cert, fmt.Sprintf("LIZE1|%s|%x|%s", addr, pin, v.Token), nil
}
func atomicWrite(root, name string, data []byte) error {
	tmp := filepath.Join(root, name+".tmp")
	if e := os.WriteFile(tmp, data, 0600); e != nil {
		return e
	}
	return os.Rename(tmp, filepath.Join(root, name))
}
func catalog(path string) ([]car, map[string]bool, error) {
	f, e := os.Open(path)
	if e != nil {
		return nil, nil, e
	}
	defer f.Close()
	var list []car
	models := map[string]bool{}
	sc := bufio.NewScanner(io.LimitReader(f, 2<<20))
	for sc.Scan() {
		l := strings.TrimSpace(strings.TrimPrefix(sc.Text(), "\ufeff"))
		if l == "" || strings.HasPrefix(l, "#") {
			continue
		}
		p := strings.Split(l, "|")
		if len(p) < 2 {
			continue
		}
		m := strings.TrimSpace(p[1])
		if !nameOK.MatchString(m) || models[m] || len(p[0]) > 64 {
			continue
		}
		title := strings.ToUpper(m[:1]) + m[1:]
		if len(p) > 3 {
			for _, meta := range strings.Split(p[3], ";") {
				if t, ok := strings.CutPrefix(meta, "title="); ok && len(t) > 0 && len(t) <= 72 {
					title = t
				}
			}
		}
		models[m] = true
		list = append(list, car{m, strings.TrimSpace(p[0]), title})
		if len(list) >= 2000 {
			break
		}
	}
	if len(list) == 0 {
		return nil, nil, errors.New("no usable models in vehicles.txt")
	}
	return list, models, sc.Err()
}
func (s *server) state() status {
	out := status{Protocol: 1, Bridge: version, Caps: []string{}}
	path := filepath.Join(s.root, "status")
	st, e := os.Stat(path)
	if e != nil || st.Size() > 512 || time.Since(st.ModTime()) > 3*time.Second || time.Since(st.ModTime()) < -time.Second {
		return out
	}
	data, e := os.ReadFile(path)
	if e != nil {
		return out
	}
	p := strings.Fields(string(data))
	if len(p) != 6 || p[0] != "1" || !nameOK.MatchString(p[1]) || (p[2] != "LIZE" && p[2] != "Kerosene") {
		return out
	}
	out.Session = p[1]
	out.Mode = p[2]
	out.Version = p[3]
	out.Ready = p[4] == "1"
	for _, a := range strings.Split(p[5], ",") {
		if allowed[a] {
			out.Caps = append(out.Caps, a)
		}
	}
	return out
}
func send(w http.ResponseWriter, code int, obj any) {
	w.Header().Set("Content-Type", "application/json")
	w.Header().Set("Cache-Control", "no-store")
	w.WriteHeader(code)
	json.NewEncoder(w).Encode(obj)
}
func result(w http.ResponseWriter, code int, msg string) {
	send(w, code, map[string]string{"result": msg})
}
func (s *server) ServeHTTP(w http.ResponseWriter, r *http.Request) {
	who, _, err := net.SplitHostPort(r.RemoteAddr)
	if err != nil || who != s.peer || r.Header.Get("Origin") != "" || subtle.ConstantTimeCompare([]byte(r.Header.Get("Authorization")), []byte("Bearer "+s.token)) != 1 {
		result(w, 403, "denied")
		return
	}
	switch {
	case r.Method == "GET" && r.URL.Path == "/v1/status":
		send(w, 200, s.state())
	case r.Method == "GET" && r.URL.Path == "/v1/cars":
		send(w, 200, s.cars)
	case r.Method == "POST" && r.URL.Path == "/v1/command":
		var cmd struct{ Action, Model, Session, ID string }
		dec := json.NewDecoder(http.MaxBytesReader(w, r.Body, 1024))
		dec.DisallowUnknownFields()
		if dec.Decode(&cmd) != nil || dec.Decode(&struct{}{}) != io.EOF || !allowed[cmd.Action] || len(cmd.ID) != 24 || !nameOK.MatchString(cmd.ID) {
			result(w, 400, "invalid")
			return
		}
		if cmd.Action == "spawn" {
			if !s.models[cmd.Model] {
				result(w, 400, "invalid_model")
				return
			}
		} else if cmd.Model != "" {
			result(w, 400, "invalid")
			return
		} else {
			cmd.Model = "-"
		}
		if !s.lock.TryLock() {
			result(w, 429, "busy")
			return
		}
		defer s.lock.Unlock()
		state := s.state()
		if !state.Ready || state.Session != cmd.Session {
			result(w, 409, "not_ready")
			return
		}
		supported := false
		for _, a := range state.Caps {
			if a == cmd.Action {
				supported = true
			}
		}
		if !supported {
			result(w, 409, "unsupported")
			return
		}
		if time.Since(s.last) < 650*time.Millisecond {
			result(w, 429, "busy")
			return
		}
		if s.ids == nil {
			s.ids = map[string]time.Time{}
		}
		for k, t := range s.ids {
			if time.Since(t) > time.Minute {
				delete(s.ids, k)
			}
		}
		if _, seen := s.ids[cmd.ID]; seen {
			result(w, 409, "duplicate")
			return
		}
		s.last = time.Now()
		s.ids[cmd.ID] = s.last
		req := fmt.Sprintf("%s %d %s %s %s\n", state.Session, s.last.Add(3500*time.Millisecond).UnixMilli(), cmd.ID, cmd.Action, cmd.Model)
		if e := atomicWrite(s.root, "request", []byte(req)); e != nil {
			result(w, 503, "busy")
			return
		}
		for time.Since(s.last) < 3900*time.Millisecond {
			time.Sleep(45 * time.Millisecond)
			a, e := os.ReadFile(filepath.Join(s.root, "ack"))
			if e != nil {
				continue
			}
			fields := strings.Fields(string(a))
			if len(fields) == 2 && fields[0] == cmd.ID && nameOK.MatchString(fields[1]) {
				result(w, 200, fields[1])
				return
			}
		}
		os.Remove(filepath.Join(s.root, "request"))
		result(w, 504, "unknown")
	default:
		result(w, 404, "unsupported")
	}
}
func main() {
	peer := flag.String("peer", "", "phone's Tailscale IPv4")
	addr := flag.String("host", "", "PC Tailscale IPv4 (auto if empty)")
	list := flag.String("cars", "vehicles.txt", "local Kerosene vehicles.txt")
	reset := flag.Bool("reset", false, "revoke previous pairing")
	show := flag.Bool("pair", false, "show the private pairing QR")
	prepare := flag.Bool("prepare", false, "prepare pairing without starting the listener")
	flag.Parse()
	if flag.NArg() == 1 {
		*list = flag.Arg(0)
	}
	if *peer == "" {
		input := bufio.NewReader(os.Stdin)
		fmt.Println("LIZE MOD MENU / Tailscale")
		fmt.Print("Phone Tailscale IPv4 (100.x.y.z): ")
		p, _ := input.ReadString('\n')
		*peer = strings.TrimSpace(p)
		if *list == "vehicles.txt" {
			fmt.Print("Drag Kerosene/vehicles.txt here, then press Enter: ")
			l, _ := input.ReadString('\n')
			if strings.TrimSpace(l) != "" {
				*list = strings.Trim(strings.TrimSpace(l), "\"")
			}
		}
		*show = true
	}
	if *addr == "" {
		ips, _ := net.InterfaceAddrs()
		for _, v := range ips {
			ip, _, _ := net.ParseCIDR(v.String())
			if tailIP(ip.String()) {
				if *addr != "" {
					log.Fatal("Specify -host")
				}
				*addr = ip.String()
			}
		}
	}
	if !tailIP(*addr) || !tailIP(*peer) || *addr == *peer {
		log.Fatal("Start Tailscale and use -peer PHONE_TAILSCALE_IP")
	}
	base := os.Getenv("LOCALAPPDATA")
	if base == "" {
		log.Fatal("LOCALAPPDATA not defined")
	}
	root := filepath.Join(base, "LIZE", "bridge-v1")
	if err := os.MkdirAll(root, 0700); err != nil {
		log.Fatal(err)
	}
	cars, models, e := catalog(*list)
	if e != nil {
		log.Fatal(e)
	}
	var ln net.Listener
	if !*prepare {
		ln, e = net.Listen("tcp4", net.JoinHostPort(*addr, port))
		if e != nil {
			log.Fatal(e)
		}
		defer ln.Close()
	} else if *reset {
		log.Fatal("Stop the running bridge and use -reset without -prepare")
	}
	config, cert, pair, e := privateConfig(root, *addr, *peer, *reset)
	if e != nil {
		log.Fatal(e)
	}
	image := filepath.Join(root, "pair.png")
	if e = qr.WriteFile(pair, qr.Medium, 640, image); e != nil {
		log.Fatal(e)
	}
	fmt.Printf("LIZE MOD MENU  /  Bridge %s\n%d vehicles  |  Tailscale\nPrivate pairing QR: %s\n", version, len(cars), image)
	if *show {
		viewer := filepath.Join(os.Getenv("SystemRoot"), "explorer.exe")
		if err := exec.Command(viewer, image).Start(); err != nil {
			log.Println("Open pair.png manually")
		}
	}
	if *prepare {
		return
	}
	fmt.Println("Ready. Keep this window open while playing. Ctrl+C to stop.")
	server := &server{root: root, token: config.Token, peer: *peer, cars: cars, models: models}
	go func() {
		for {
			if e := os.WriteFile(filepath.Join(root, "online"), []byte("1"), 0600); e != nil {
				log.Print(e)
			}
			time.Sleep(1500 * time.Millisecond)
		}
	}()
	svc := &http.Server{Handler: server, ReadHeaderTimeout: 4 * time.Second, ReadTimeout: 5 * time.Second, WriteTimeout: 8 * time.Second, IdleTimeout: 15 * time.Second, MaxHeaderBytes: 4096,
		TLSConfig: &tls.Config{Certificates: []tls.Certificate{cert}, MinVersion: tls.VersionTLS12}}
	log.Fatal(svc.ServeTLS(ln, "", ""))
}
