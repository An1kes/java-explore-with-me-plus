package ru.practicum.user.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.practicum.user.dto.NewUserRequest;
import ru.practicum.user.dto.UserDto;
import ru.practicum.user.exception.ConflictException;
import ru.practicum.user.exception.NotFoundException;
import ru.practicum.user.mapper.UserMapper;
import ru.practicum.user.model.User;
import ru.practicum.user.repository.UserRepository;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class UserService {
    private final UserRepository userRepository;

    public List<UserDto> getUsers(List<Long> ids, int from, int size) {
        Pageable pageable = PageRequest.of(from / size, size);
        log.info("Getting users with ids: {}, from: {}, size: {}", ids, from, size);

        if (ids != null && !ids.isEmpty()) {
            return userRepository.findAllByIdIn(ids, pageable).getContent().stream()
                    .map(UserMapper::toUserDto)
                    .collect(Collectors.toList());
        }
        return userRepository.findAll(pageable).getContent().stream()
                .map(UserMapper::toUserDto)
                .collect(Collectors.toList());
    }

    @Transactional
    public UserDto addUser(NewUserRequest userRequest) {
        log.info("Adding user: {}", userRequest);

        if (userRepository.existsByEmail(userRequest.getEmail())) {
            throw new ConflictException("User with email " + userRequest.getEmail() + " already exists");
        }

        User user = UserMapper.toUser(userRequest);
        User saved = userRepository.save(user);
        log.info("User created with id: {}", saved.getId());
        return UserMapper.toUserDto(saved);
    }

    @Transactional
    public void deleteUser(long userId) {
        log.info("Deleting user with id: {}", userId);
        if (!userRepository.existsById(userId)) {
            throw new NotFoundException("User with id " + userId + " not found");
        }
        userRepository.deleteById(userId);
        log.info("User with id {} deleted", userId);
    }

    public boolean checkUserExists(Long userId) {
        return userRepository.existsById(userId);
    }

    public UserDto getUserById(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new NotFoundException("User with id " + userId + " not found"));
        return UserMapper.toUserDto(user);
    }
}