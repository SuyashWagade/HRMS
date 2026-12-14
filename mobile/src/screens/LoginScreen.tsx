import React, { useState } from 'react';
import { ActivityIndicator, Pressable, StyleSheet, Text, TextInput, View } from 'react-native';
import { Controller, useForm } from 'react-hook-form';
import { z } from 'zod';
import { zodResolver } from '@hookform/resolvers/zod';
import { getApiBaseUrl, mobileApiFetch, setApiBaseUrl } from '../api/client';
import { useAuthStore, type MobileUser } from '../store/authStore';

const loginSchema = z.object({
  email: z.string().email('Enter a valid work email'),
  password: z.string().min(1, 'Password is required'),
});

type LoginForm = z.infer<typeof loginSchema>;

export function LoginScreen() {
  const setSession = useAuthStore((s) => s.setSession);
  const [serverError, setServerError] = useState<string | null>(null);
  const [showPassword, setShowPassword] = useState(false);
  const [serverUrl, setServerUrl] = useState(getApiBaseUrl());

  const {
    control,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<LoginForm>({
    resolver: zodResolver(loginSchema),
    defaultValues: { email: '', password: '' },
  });

  const onSubmit = async (values: LoginForm) => {
    setServerError(null);
    setApiBaseUrl(serverUrl);
    try {
      const res = await mobileApiFetch<{
        accessToken: string;
        refreshToken: string;
        user: MobileUser;
      }>('/api/v1/auth/login', {
        method: 'POST',
        body: JSON.stringify(values),
      });
      await setSession(res.accessToken, res.refreshToken, res.user);
    } catch (e) {
      setServerError(e instanceof Error ? e.message : 'Cannot reach server');
    }
  };

  return (
    <View style={styles.container}>
      <Text style={styles.title}>Enterprise HRMS</Text>
      <Text style={styles.subtitle}>Employee & Manager Mobile</Text>

      <Text style={styles.label}>Server URL</Text>
      <TextInput
        style={styles.input}
        autoCapitalize="none"
        keyboardType="url"
        value={serverUrl}
        onChangeText={setServerUrl}
        placeholder="http://localhost:8080"
      />

      <Text style={styles.label}>Work Email</Text>
      <Controller
        control={control}
        name="email"
        render={({ field: { onChange, value } }) => (
          <TextInput
            style={styles.input}
            autoCapitalize="none"
            keyboardType="email-address"
            value={value}
            onChangeText={onChange}
            placeholder="admin@company.com"
          />
        )}
      />
      {errors.email && <Text style={styles.error}>{errors.email.message}</Text>}

      <Text style={styles.label}>Password</Text>
      <View style={styles.passwordRow}>
        <Controller
          control={control}
          name="password"
          render={({ field: { onChange, value } }) => (
            <TextInput
              style={styles.passwordInput}
              secureTextEntry={!showPassword}
              value={value}
              onChangeText={onChange}
              placeholder="Password"
            />
          )}
        />
        <Pressable style={styles.toggleBtn} onPress={() => setShowPassword((prev) => !prev)}>
          <Text style={styles.toggleText}>{showPassword ? 'Hide' : 'Show'}</Text>
        </Pressable>
      </View>
      {errors.password && <Text style={styles.error}>{errors.password.message}</Text>}

      {serverError && <Text style={styles.error}>{serverError}</Text>}

      <Pressable style={styles.button} onPress={handleSubmit(onSubmit)} disabled={isSubmitting}>
        {isSubmitting ? <ActivityIndicator color="#fff" /> : <Text style={styles.buttonText}>Sign In</Text>}
      </Pressable>
    </View>
  );
}

const styles = StyleSheet.create({
  container: { flex: 1, justifyContent: 'center', padding: 24, backgroundColor: '#f5f7fb' },
  title: { fontSize: 26, fontWeight: '700', color: '#111827', marginBottom: 4 },
  subtitle: { fontSize: 15, color: '#6b7280', marginBottom: 20 },
  label: { fontSize: 14, fontWeight: '600', color: '#374151', marginTop: 12, marginBottom: 4 },
  input: {
    backgroundColor: '#fff',
    borderWidth: 1,
    borderColor: '#d1d5db',
    borderRadius: 8,
    paddingHorizontal: 12,
    paddingVertical: 10,
    fontSize: 15,
    color: '#111827',
  },
  passwordRow: {
    flexDirection: 'row',
    alignItems: 'center',
    backgroundColor: '#fff',
    borderWidth: 1,
    borderColor: '#d1d5db',
    borderRadius: 8,
  },
  passwordInput: {
    flex: 1,
    paddingHorizontal: 12,
    paddingVertical: 10,
    fontSize: 15,
    color: '#111827',
  },
  toggleBtn: {
    paddingHorizontal: 14,
    paddingVertical: 10,
  },
  toggleText: {
    color: '#1d4ed8',
    fontWeight: '600',
    fontSize: 14,
  },
  error: { color: '#dc2626', fontSize: 13, marginTop: 6 },
  button: {
    marginTop: 20,
    backgroundColor: '#1d4ed8',
    borderRadius: 8,
    paddingVertical: 14,
    alignItems: 'center',
  },
  buttonText: { color: '#fff', fontSize: 16, fontWeight: '600' },
});
