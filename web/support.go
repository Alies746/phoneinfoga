package web

import (
	"net/http"
	"sync"
	"time"

	"github.com/gin-gonic/gin"
	"github.com/gorilla/websocket"
)

type supportPeer struct {
	conn *websocket.Conn
	role string
	mu   sync.Mutex
}

type supportRoom struct {
	peers   map[*supportPeer]struct{}
	expires time.Time
}

var supportRooms = struct {
	sync.Mutex
	rooms map[string]*supportRoom
}{
	rooms: make(map[string]*supportRoom),
}

var supportUpgrader = websocket.Upgrader{
	ReadBufferSize:  1024,
	WriteBufferSize: 1024,
	CheckOrigin:     func(_ *http.Request) bool { return true },
}

func validSupportCode(code string) bool {
	if len(code) < 6 || len(code) > 32 {
		return false
	}
	for _, char := range code {
		if (char < 'a' || char > 'z') &&
			(char < 'A' || char > 'Z') &&
			(char < '0' || char > '9') {
			return false
		}
	}
	return true
}

func supportWebSocket(c *gin.Context) {
	code := c.Query("room")
	role := c.Query("role")
	if !validSupportCode(code) || (role != "owner" && role != "viewer") {
		c.JSON(http.StatusBadRequest, gin.H{"success": false, "error": "invalid support session"})
		return
	}

	conn, err := supportUpgrader.Upgrade(c.Writer, c.Request, nil)
	if err != nil {
		return
	}

	peer := &supportPeer{conn: conn, role: role}
	supportRooms.Lock()
	room, ok := supportRooms.rooms[code]
	if !ok || time.Now().After(room.expires) {
		room = &supportRoom{
			peers:   make(map[*supportPeer]struct{}),
			expires: time.Now().Add(30 * time.Minute),
		}
		supportRooms.rooms[code] = room
	}

	for existing := range room.peers {
		if existing.role == role {
			supportRooms.Unlock()
			conn.WriteJSON(map[string]interface{}{"type": "error", "message": "session role already connected"})
			conn.Close()
			return
		}
	}
	room.peers[peer] = struct{}{}
	supportRooms.Unlock()

	defer func() {
		supportRooms.Lock()
		delete(room.peers, peer)
		if len(room.peers) == 0 {
			delete(supportRooms.rooms, code)
		} else {
			for existing := range room.peers {
				existing.mu.Lock()
				existing.conn.WriteJSON(map[string]interface{}{"type": "peer_left", "role": role})
				existing.mu.Unlock()
			}
		}
		supportRooms.Unlock()
		conn.Close()
	}()

	for {
		_, message, err := conn.ReadMessage()
		if err != nil {
			return
		}

		supportRooms.Lock()
		for existing := range room.peers {
			if existing == peer {
				continue
			}
			existing.mu.Lock()
			err := existing.conn.WriteMessage(websocket.TextMessage, message)
			existing.mu.Unlock()
			if err != nil {
				delete(room.peers, existing)
			}
		}
		supportRooms.Unlock()
	}
}
