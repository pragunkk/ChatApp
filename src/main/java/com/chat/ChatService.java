package com.chat;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Service to handle all business logic and file I/O.
 * This is a singleton (managed by Spring) so we use 'synchronized'
 * to make file access thread-safe.
 */
@Service
public class ChatService {

    private static final String USERS_FILE = "users.json";
    private static final String ROOMS_FILE = "user_rooms.json";
    private static final String HISTORY_DIR = "chat_history";

    // In-memory cache of room memberships.
    // Maps roomCode -> Set<Username>
    private final Map<String, List<String>> roomMemberships = new ConcurrentHashMap<>();

    // Ensure history directory exists on startup
    public ChatService() {
        new File(HISTORY_DIR).mkdirs();
        // Load existing room memberships from the file
        JSONObject allUserRooms = readJsonFile(ROOMS_FILE);
        for (String user : allUserRooms.keySet()) {
            try {
                JSONArray rooms = allUserRooms.getJSONArray(user);
                for (int i = 0; i < rooms.length(); i++) {
                    String roomCode = rooms.getString(i);
                    addUserToRoomCache(user, roomCode);
                }
            } catch (JSONException e) {
                System.err.println("Error loading rooms for user " + user + ": " + e.getMessage());
            }
        }
    }

    // --- User Management ---

    /**
     * Attempts to register a new user.
     * @return true on success, false if user already exists or save fails.
     */
    public synchronized boolean registerUser(String username, String password) {
        JSONObject users = readJsonFile(USERS_FILE);
        if (users.has(username)) {
            return false; // User already exists
        }
        users.put(username, new JSONObject().put("password", password));
        
        try {
            writeJsonFile(USERS_FILE, users);
            return true;
        } catch (IOException e) {
            System.err.println("CRITICAL: Failed to write to users.json: " + e.getMessage());
            return false; // Tell the controller the registration failed
        }
    }

    /**
     * Attempts to log in a user.
     * @return true on success, false if user/password is wrong.
     */
    public synchronized boolean loginUser(String username, String password) {
        JSONObject users = readJsonFile(USERS_FILE);
        return users.has(username) &&
               users.getJSONObject(username).getString("password").equals(password);
    }

    // --- Room Management ---

    /**
     * Gets the list of rooms a user is a member of.
     */
    public synchronized List<String> getUserRooms(String username) {
        JSONObject userRooms = readJsonFile(ROOMS_FILE);
        if (!userRooms.has(username)) {
            return new ArrayList<>();
        }
        JSONArray rooms = userRooms.getJSONArray(username);
        List<String> roomList = new ArrayList<>();
        for (int i = 0; i < rooms.length(); i++) {
            roomList.add(rooms.getString(i));
        }
        return roomList;
    }

    /**
     * Creates a new chat room.
     * @return The 4-digit room code.
     */
    public synchronized String createRoom(String username) {
        String roomCode;
        do {
            roomCode = String.format("%04d", new Random().nextInt(10000));
        } while (roomExists(roomCode)); // Ensure unique room code

        // Create the log file
        getHistoryFile(roomCode);
        
        // Add user to the room
        joinRoom(username, roomCode);
        return roomCode;
    }

    /**
     * Adds a user to a room's membership list.
     * @return true if room exists and save succeeds, false otherwise.
     */
    public synchronized boolean joinRoom(String username, String roomCode) {
        if (!roomExists(roomCode)) {
            return false;
        }

        // Update JSON file
        JSONObject userRooms = readJsonFile(ROOMS_FILE);
        JSONArray rooms = userRooms.optJSONArray(username, new JSONArray());
        
        // Check if already in list
        boolean found = false;
        for (int i = 0; i < rooms.length(); i++) {
            if (rooms.getString(i).equals(roomCode)) {
                found = true;
                break;
            }
        }
        if (!found) {
            rooms.put(roomCode);
        }
        
        userRooms.put(username, rooms);
        
        // --- FIX ---
        // Added try-catch block to handle the IOException
        try {
            writeJsonFile(ROOMS_FILE, userRooms);
        } catch (IOException e) {
            System.err.println("CRITICAL: Failed to write to user_rooms.json: " + e.getMessage());
            return false; // Tell controller the join failed
        }
        // --- END FIX ---

        // Update in-memory cache
        addUserToRoomCache(username, roomCode);
        return true;
    }

    /**
     * Checks if a room's log file exists.
     */
    public boolean roomExists(String roomCode) {
        return new File(HISTORY_DIR, roomCode + ".log").exists();
    }

    /**
     * Gets a list of usernames in a specific room.
     */
    public List<String> getRoomMembers(String roomCode) {
        return roomMemberships.getOrDefault(roomCode, Collections.emptyList());
    }

    private void addUserToRoomCache(String username, String roomCode) {
        roomMemberships.computeIfAbsent(roomCode, k -> new ArrayList<>()).add(username);
    }

    // --- Chat History ---

    /**
     * Appends a message to a room's log file.
     */
    public void logMessage(String roomCode, String message) {
        String logEntry = message + "\n";
        try {
            Files.write(
                Paths.get(getHistoryFile(roomCode).toURI()),
                logEntry.getBytes(),
                StandardOpenOption.APPEND, StandardOpenOption.CREATE
            );
        } catch (IOException e) {
            System.err.println("Error logging message: " + e.getMessage());
        }
    }

    /**
     * Reads all lines from a room's log file.
     */
    public List<String> getRoomHistory(String roomCode) {
        File logFile = getHistoryFile(roomCode);
        if (!logFile.exists()) {
            return new ArrayList<>();
        }
        try {
            return Files.readAllLines(logFile.toPath());
        } catch (IOException e) {
            System.err.println("Error reading history: " + e.getMessage());
            return new ArrayList<>();
        }
    }

    private File getHistoryFile(String roomCode) {
        return new File(HISTORY_DIR, roomCode + ".log");
    }

    // --- JSON File Utilities ---

    private synchronized JSONObject readJsonFile(String filename) {
        try {
            File f = new File(filename);
            if (!f.exists()) {
                // Create empty file if not found
                try {
                    if (filename.equals(USERS_FILE)) {
                        writeJsonFile(filename, new JSONObject().put("admin", new JSONObject().put("password", "admin")));
                    } else {
                         writeJsonFile(filename, new JSONObject());
                    }
                } catch (IOException e) {
                    System.err.println("CRITICAL: Failed to create " + filename + ": " + e.getMessage());
                }
            }
            String content = new String(Files.readAllBytes(Paths.get(filename)));
            if (content.isEmpty()) {
                return new JSONObject();
            }
            return new JSONObject(content);
        } catch (IOException | JSONException e) {
            System.err.println("Error reading " + filename + ": " + e.getMessage());
            return new JSONObject(); // Return empty object on error
        }
    }

    private synchronized void writeJsonFile(String filename, JSONObject json) throws IOException {
        try (FileWriter file = new FileWriter(filename)) {
            file.write(json.toString(4)); // Pretty print with 4-space indent
            file.flush();
        } catch (IOException e) {
            System.err.println("Error writing " + filename + ": " + e.getMessage());
            throw e; // Re-throw the exception
        }
    }
}