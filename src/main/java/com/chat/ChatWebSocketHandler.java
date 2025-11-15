package com.chat;

import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Handles all live WebSocket traffic.
 */
@Component
public class ChatWebSocketHandler extends TextWebSocketHandler {

    @Autowired
    private ChatService chatService;

    // Maps roomCode -> List of sessions in that room
    private final Map<String, List<WebSocketSession>> roomSessions = new ConcurrentHashMap<>();
    
    // Maps sessionID -> Username
    private final Map<String, String> sessionUsernames = new ConcurrentHashMap<>();
    
    // Maps sessionID -> RoomCode
    private final Map<String, String> sessionRooms = new ConcurrentHashMap<>();

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        System.out.println("New connection: " + session.getId());
        // At this point, we don't know the user or room.
        // We'll wait for a "JOIN" message.
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
        String payload = message.getPayload();
        JSONObject json = new JSONObject(payload);
        String type = json.getString("type");

        switch (type) {
            case "JOIN":
                handleJoin(session, json);
                break;
            case "CHAT":
                handleChat(session, json);
                break;
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) throws Exception {
        System.out.println("Connection closed: " + session.getId());
        
        String username = sessionUsernames.remove(session.getId());
        String roomCode = sessionRooms.remove(session.getId());

        if (username != null && roomCode != null) {
            // Remove session from room
            List<WebSocketSession> sessions = roomSessions.get(roomCode);
            if (sessions != null) {
                sessions.remove(session);
                if (sessions.isEmpty()) {
                    roomSessions.remove(roomCode); // Clean up empty room
                }
            }
            
            // Broadcast leave message
            String serverMessage = "SERVER: " + username + " has left.";
            chatService.logMessage(roomCode, serverMessage);
            broadcast(roomCode, createServerMessageJson(serverMessage));
        }
    }
    
    private void handleJoin(WebSocketSession session, JSONObject json) throws IOException {
        String username = json.getString("username");
        String roomCode = json.getString("roomCode");

        // Store session mappings
        sessionUsernames.put(session.getId(), username);
        sessionRooms.put(session.getId(), roomCode);

        // Add session to room
        roomSessions.computeIfAbsent(roomCode, k -> new CopyOnWriteArrayList<>()).add(session);

        // Broadcast join message
        String serverMessage = "SERVER: " + username + " has joined.";
        chatService.logMessage(roomCode, serverMessage);
        broadcast(roomCode, createServerMessageJson(serverMessage));
    }

    private void handleChat(WebSocketSession session, JSONObject json) throws IOException {
        String username = sessionUsernames.get(session.getId());
        String roomCode = sessionRooms.get(session.getId());
        String chatMessage = json.getString("message");

        if (username == null || roomCode == null) {
            return; // Not joined
        }

        String fullMessage = username + ": " + chatMessage;
        chatService.logMessage(roomCode, fullMessage);
        
        // Create the JSON message to broadcast
        JSONObject messageJson = new JSONObject();
        messageJson.put("type", "CHAT");
        messageJson.put("sender", username);
        messageJson.put("message", chatMessage);

        // MODIFICATION: Call the new broadcast method that excludes the sender
        broadcast(roomCode, messageJson, session);
    }

    /**
     * Sends a message to all clients in a specific room.
     * (Used for SERVER messages)
     */
    private void broadcast(String roomCode, JSONObject message) throws IOException {
        List<WebSocketSession> sessions = roomSessions.get(roomCode);
        if (sessions == null) {
            return;
        }

        for (WebSocketSession session : sessions) {
            if (session.isOpen()) {
                session.sendMessage(new TextMessage(message.toString()));
            }
        }
    }
    
    /**
     * NEW (Overloaded): Sends a message to all clients in a room
     * *except* the original sender.
     * (Used for CHAT messages)
     */
    private void broadcast(String roomCode, JSONObject message, WebSocketSession sender) throws IOException {
        List<WebSocketSession> sessions = roomSessions.get(roomCode);
        if (sessions == null) {
            return;
        }

        for (WebSocketSession session : sessions) {
            // Send to everyone *except* the sender
            if (session.isOpen() && !session.getId().equals(sender.getId())) {
                session.sendMessage(new TextMessage(message.toString()));
            }
        }
    }
    
    private JSONObject createServerMessageJson(String message) {
        JSONObject json = new JSONObject();
        json.put("type", "SERVER");
        json.put("message", message.substring("SERVER: ".length())); // Send clean message
        return json;
    }
}