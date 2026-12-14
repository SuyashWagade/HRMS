import React, { useState } from 'react';
import { ActivityIndicator, FlatList, Pressable, StyleSheet, Text, TextInput, View } from 'react-native';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { mobileApiFetch } from '../api/client';
import { useAuthStore } from '../store/authStore';

interface DailyRecord {
  id: string;
  businessDate: string;
  status: string;
  flags: string[];
  netWorkedMinutes: number;
}

export function AttendanceScreen() {
  const user = useAuthStore((s) => s.user);
  const qc = useQueryClient();
  const isManager = Boolean(
    user?.roles.some((r) => ['HR_ADMIN', 'HR_EXECUTIVE', 'DEPT_MANAGER', 'TEAM_LEADER'].includes(r))
  );

  const [tab, setTab] = useState<'MINE' | 'TEAM'>('MINE');
  const [regDate, setRegDate] = useState(new Date().toISOString().slice(0, 10));
  const [regReason, setRegReason] = useState('');
  const [msg, setMsg] = useState<string | null>(null);

  const today = new Date().toISOString().slice(0, 10);
  const thirtyDaysAgo = new Date(Date.now() - 30 * 86400000).toISOString().slice(0, 10);

  const myHistoryQuery = useQuery({
    queryKey: ['mobile-att-history'],
    queryFn: () => mobileApiFetch<DailyRecord[]>(`/api/v1/attendance/my/history?from=${thirtyDaysAgo}&to=${today}`),
    enabled: tab === 'MINE',
  });

  const teamQuery = useQuery({
    queryKey: ['mobile-att-team', today],
    queryFn: () => mobileApiFetch<DailyRecord[]>(`/api/v1/attendance/team?date=${today}`),
    enabled: tab === 'TEAM' && isManager,
  });

  const regMutation = useMutation({
    mutationFn: () =>
      mobileApiFetch('/api/v1/attendance/regularizations', {
        method: 'POST',
        body: JSON.stringify({
          businessDate: regDate,
          requestedInTime: `${regDate}T03:30:00Z`,
          requestedOutTime: `${regDate}T12:30:00Z`,
          reason: regReason,
        }),
      }),
    onSuccess: () => {
      setMsg('Regularisation submitted for approval');
      setRegReason('');
      qc.invalidateQueries({ queryKey: ['mobile-att-history'] });
    },
    onError: (e: Error) => setMsg(e.message),
  });

  const activeData = tab === 'MINE' ? myHistoryQuery.data : teamQuery.data;
  const isLoading = tab === 'MINE' ? myHistoryQuery.isLoading : teamQuery.isLoading;

  return (
    <View style={styles.container}>
      {isManager && (
        <View style={styles.segment}>
          <Pressable style={[styles.segBtn, tab === 'MINE' && styles.segActive]} onPress={() => setTab('MINE')}>
            <Text style={tab === 'MINE' ? styles.segTextActive : styles.segText}>My History</Text>
          </Pressable>
          <Pressable style={[styles.segBtn, tab === 'TEAM' && styles.segActive]} onPress={() => setTab('TEAM')}>
            <Text style={tab === 'TEAM' ? styles.segTextActive : styles.segText}>Team Today</Text>
          </Pressable>
        </View>
      )}

      {tab === 'MINE' && (
        <View style={styles.card}>
          <Text style={styles.cardTitle}>Request Regularisation</Text>
          <TextInput style={styles.input} value={regDate} onChangeText={setRegDate} placeholder="YYYY-MM-DD" />
          <TextInput
            style={styles.input}
            value={regReason}
            onChangeText={setRegReason}
            placeholder="Reason (e.g. Missed checkout)"
          />
          {msg && <Text style={styles.msg}>{msg}</Text>}
          <Pressable
            style={styles.btn}
            onPress={() => regMutation.mutate()}
            disabled={!regReason || regMutation.isPending}
          >
            <Text style={styles.btnText}>Submit Regularisation</Text>
          </Pressable>
        </View>
      )}

      {isLoading ? (
        <ActivityIndicator />
      ) : (
        <FlatList
          data={activeData ?? []}
          keyExtractor={(item) => item.id}
          ListEmptyComponent={<Text style={styles.empty}>No attendance records found.</Text>}
          renderItem={({ item }) => (
            <View style={styles.card}>
              <Text style={styles.date}>{item.businessDate} — {item.status}</Text>
              <Text style={styles.meta}>
                Net: {Math.floor(item.netWorkedMinutes / 60)}h {item.netWorkedMinutes % 60}m
                {item.flags.length > 0 ? ` • ${item.flags.join(', ')}` : ''}
              </Text>
            </View>
          )}
        />
      )}
    </View>
  );
}

const styles = StyleSheet.create({
  container: { flex: 1, padding: 16, backgroundColor: '#f5f7fb' },
  segment: { flexDirection: 'row', marginBottom: 12, borderRadius: 8, overflow: 'hidden', borderWidth: 1, borderColor: '#d1d5db' },
  segBtn: { flex: 1, paddingVertical: 10, alignItems: 'center', backgroundColor: '#fff' },
  segActive: { backgroundColor: '#1d4ed8' },
  segText: { color: '#374151', fontWeight: '600' },
  segTextActive: { color: '#fff', fontWeight: '600' },
  card: { backgroundColor: '#fff', padding: 12, borderRadius: 8, marginBottom: 10, borderWidth: 1, borderColor: '#e5e7eb' },
  cardTitle: { fontSize: 15, fontWeight: '700', marginBottom: 8, color: '#111827' },
  input: { borderWidth: 1, borderColor: '#d1d5db', borderRadius: 6, padding: 8, marginBottom: 8 },
  btn: { backgroundColor: '#1d4ed8', paddingVertical: 10, borderRadius: 6, alignItems: 'center' },
  btnText: { color: '#fff', fontWeight: '600' },
  date: { fontSize: 15, fontWeight: '600', color: '#111827' },
  meta: { fontSize: 13, color: '#4b5563', marginTop: 4 },
  empty: { color: '#6b7280', textAlign: 'center', marginTop: 24 },
  msg: { color: '#1d4ed8', marginBottom: 8, fontSize: 13 },
});

