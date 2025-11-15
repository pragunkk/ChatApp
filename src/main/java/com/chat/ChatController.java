package com.chat;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Handles all HTTP requests (Login, Register, Room Management).
 * This is the REST API for the frontend.
 */
@RestController
@RequestMapping("/api")
public class ChatController {

    @Autowired
    private ChatService chatService;

    // Payload structure for login/register
    record AuthRequest(String username, String password) {}

    @PostMapping("/register")
    public ResponseEntity<?> register(@RequestBody AuthRequest request) {
        boolean success = chatService.registerUser(request.username(), request.password());
        if (success) {
            return ResponseEntity.ok().build();
        } else {
            return ResponseEntity.status(HttpStatus.CONFLICT).body("User already exists.");
        }
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody AuthRequest request) {
        boolean success = chatService.loginUser(request.username(), request.password());
        if (success) {
            return ResponseEntity.ok().build();
        } else {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("Invalid credentials.");
        }
    }

    @GetMapping("/user/{username}/rooms")
    public ResponseEntity<List<String>> getUserRooms(@PathVariable String username) {
        return ResponseEntity.ok(chatService.getUserRooms(username));
    }

    @GetMapping("/room/{roomCode}/history")
    public ResponseEntity<List<String>> getRoomHistory(@PathVariable String roomCode) {
        if (!chatService.roomExists(roomCode)) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(chatService.getRoomHistory(roomCode));
    }

    // Payload structure for joining
    record RoomRequest(String username, String roomCode) {}

    @PostMapping("/room/join")
    public ResponseEntity<?> joinRoom(@RequestBody RoomRequest request) {
        boolean success = chatService.joinRoom(request.username(), request.roomCode());
        if (success) {
            return ResponseEntity.ok().build();
        } else {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Room does not exist.");
        }
    }

    // Payload structure for creating
    record CreateRoomRequest(String username) {}

    @PostMapping("/room/create")
    public ResponseEntity<Map<String, String>> createRoom(@RequestBody CreateRoomRequest request) {
        String roomCode = chatService.createRoom(request.username());
        return ResponseEntity.ok(Map.of("roomCode", roomCode));
    }
}