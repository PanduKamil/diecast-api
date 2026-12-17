package com.dudus.diecast_api.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import com.dudus.diecast_api.dto.LoginRequest;
import com.dudus.diecast_api.dto.RegisterRequest;
import com.dudus.diecast_api.model.Users;
import com.dudus.diecast_api.repository.UsersRepository;
import com.dudus.diecast_api.security.JwtUtil;

import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Map;


@RestController
@RequestMapping("api/auth")
public class AuthController {
    private final UsersRepository usersRepository;
    private final JwtUtil jwtUtil;
    private final PasswordEncoder passwordEncoder;

    public AuthController(UsersRepository usersRepository, JwtUtil jwtUtil, PasswordEncoder passwordEncoder){
        this.usersRepository = usersRepository;
        this.jwtUtil = jwtUtil;
        this.passwordEncoder = passwordEncoder;
    }
    @PostMapping("/login")
    public ResponseEntity<Map<String, String>> login(@RequestBody LoginRequest request){
        String username = request.username();
        String password = request.password();

        if (username == null || username.isBlank() || password == null || password.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("message", "Username dan password wajib diisi"));
        }
        Users user = usersRepository.findByUsername(username);
        

        if (user == null || !passwordEncoder.matches(password, user.getPasswordHash())) {
            return ResponseEntity.status(401)
                    .body(Map.of("message", "Username atau Password salah"));
        }
        String token =jwtUtil.generateToken(username, user.getRole());
        return ResponseEntity.ok(Map.of(
            "token", token,
            "role", user.getRole()));
    }
    @PostMapping("/register")
    public ResponseEntity<Map<String, String>> register(@RequestBody RegisterRequest request){
        String username = request.username();
        String password = request.password();

        if (username == null || username.isBlank() || password == null || password.length() < 8) {
            return ResponseEntity.badRequest()
            .body(Map.of("message", "Username dan password wajib diisi dan password minimal 8 karakter"));
            }

        if (usersRepository.findByUsername(username) != null) {
            return ResponseEntity.status(409)
                        .body(Map.of("message", "Username sudah dipakai"));
        }

        Users user = new Users();
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(password));
        user.setRole("RESELLER");
        usersRepository.save(user);

        return ResponseEntity.ok(Map.of("message", "Register Berhasil"));
    }
}
