import React from 'react';
import { ActivityIndicator, Pressable, StyleSheet, Text, View } from 'react-native';
import { useQuery } from '@tanstack/react-query';
import { mobileApiFetch } from '../api/client';
import { useAuthStore } from '../store/authStore';

interface EmployeeProfile {
  id: string;
  employeeCode: string;
  firstName: string;
  lastName: string;
  workEmail: string;
  phoneNumber: string;
  status: string;
  dateOfJoining: string;
}

export function ProfileScreen() {
  const { user, getStoredRefreshToken, clearSession } = useAuthStore();

  const profileQuery = useQuery({
    queryKey: ['my-profile', user?.employeeId],
    queryFn: () => mobileApiFetch<EmployeeProfile>(`/api/v1/employees/${user!.employeeId}`),
    enabled: Boolean(user?.employeeId),
  });

  const handleLogout = async () => {
    const rt = await getStoredRefreshToken();
    if (rt) {
      await mobileApiFetch('/api/v1/auth/logout', {
        method: 'POST',
        body: JSON.stringify({ refreshToken: rt }),
      }).catch(() => {});
    }
    await clearSession();
  };

  return (
    <View style={styles.container}>
      <Text style={styles.heading}>Profile</Text>
      <View style={styles.card}>
        <Text style={styles.email}>{user?.email}</Text>
        <Text style={styles.meta}>Roles: {user?.roles.join(', ')}</Text>
      </View>

      {user?.employeeId && (
        <View style={styles.card}>
          {profileQuery.isLoading && <ActivityIndicator />}
          {profileQuery.data && (
            <>
              <Text style={styles.name}>
                {profileQuery.data.firstName} {profileQuery.data.lastName} ({profileQuery.data.employeeCode})
              </Text>
              <Text style={styles.meta}>Status: {profileQuery.data.status}</Text>
              <Text style={styles.meta}>Phone: {profileQuery.data.phoneNumber}</Text>
              <Text style={styles.meta}>Joined: {profileQuery.data.dateOfJoining}</Text>
            </>
          )}
        </View>
      )}

      <Pressable style={styles.logoutBtn} onPress={handleLogout}>
        <Text style={styles.logoutText}>Sign Out</Text>
      </Pressable>
    </View>
  );
}

const styles = StyleSheet.create({
  container: { flex: 1, padding: 16, backgroundColor: '#f5f7fb' },
  heading: { fontSize: 22, fontWeight: '700', marginBottom: 12, color: '#111827' },
  card: { backgroundColor: '#fff', padding: 16, borderRadius: 8, marginBottom: 12, borderWidth: 1, borderColor: '#e5e7eb' },
  name: { fontSize: 17, fontWeight: '600', color: '#111827', marginBottom: 4 },
  email: { fontSize: 16, fontWeight: '600', color: '#111827' },
  meta: { fontSize: 14, color: '#4b5563', marginTop: 4 },
  logoutBtn: { marginTop: 12, backgroundColor: '#dc2626', paddingVertical: 12, borderRadius: 8, alignItems: 'center' },
  logoutText: { color: '#fff', fontWeight: '600', fontSize: 15 },
});

