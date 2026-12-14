import React, { useState } from 'react';
import { ActivityIndicator, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { mobileApiFetch } from '../api/client';
import { useAuthStore } from '../store/authStore';

interface PunchItem {
  id: string;
  punchType: 'IN' | 'OUT';
  serverTime: string;
}

interface DailySummary {
  daily: {
    businessDate: string;
    status: string;
    flags: string[];
    expectedExitTime: string | null;
    netWorkedMinutes: number;
  };
  punches: PunchItem[];
}

const GAP_TYPES = ['LUNCH', 'PERSONAL', 'OFFICIAL_WORK', 'CLIENT_VISIT', 'BANK_WORK', 'MEDICAL'] as const;

function randomUuid(): string {
  return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (c) => {
    const r = (Math.random() * 16) | 0;
    const v = c === 'x' ? r : (r & 0x3) | 0x8;
    return v.toString(16);
  });
}

export function HomeScreen() {
  const user = useAuthStore((s) => s.user);
  const qc = useQueryClient();
  const [selectedGap, setSelectedGap] = useState<(typeof GAP_TYPES)[number]>('LUNCH');
  const [errorMsg, setErrorMsg] = useState<string | null>(null);

  const todayQuery = useQuery({
    queryKey: ['mobile-att-today'],
    queryFn: () => mobileApiFetch<DailySummary>('/api/v1/attendance/my/today'),
    retry: false,
  });

  const lastPunch = todayQuery.data?.punches[todayQuery.data.punches.length - 1];
  const nextPunchType: 'IN' | 'OUT' = lastPunch?.punchType === 'IN' ? 'OUT' : 'IN';
  const isReturningFromOut = lastPunch?.punchType === 'OUT';

  const punchMutation = useMutation({
    mutationFn: () =>
      mobileApiFetch<DailySummary>('/api/v1/attendance/punches', {
        method: 'POST',
        body: JSON.stringify({
          clientEventId: randomUuid(),
          punchType: nextPunchType,
          gapType: isReturningFromOut ? selectedGap : undefined,
          source: 'MOBILE',
        }),
      }),
    onSuccess: () => {
      setErrorMsg(null);
      qc.invalidateQueries({ queryKey: ['mobile-att-today'] });
      qc.invalidateQueries({ queryKey: ['mobile-att-history'] });
    },
    onError: (e: Error) => setErrorMsg(e.message),
  });

  const daily = todayQuery.data?.daily;
  const hrs = daily ? Math.floor(daily.netWorkedMinutes / 60) : 0;
  const mins = daily ? daily.netWorkedMinutes % 60 : 0;

  return (
    <ScrollView style={styles.container}>
      <Text style={styles.greeting}>Hello, {user?.email}</Text>

      <View style={styles.card}>
        <Text style={styles.cardTitle}>Today&apos;s Attendance</Text>
        {todayQuery.isLoading ? (
          <ActivityIndicator />
        ) : daily ? (
          <>
            <Text style={styles.status}>
              Status: {daily.status} {daily.flags.length > 0 ? `(${daily.flags.join(', ')})` : ''}
            </Text>
            <Text style={styles.meta}>Worked: {hrs}h {mins}m</Text>
            {daily.expectedExitTime && (
              <Text style={styles.meta}>
                Expected Exit: {new Date(daily.expectedExitTime).toLocaleTimeString()}
              </Text>
            )}
          </>
        ) : (
          <Text style={styles.meta}>Not checked in yet today.</Text>
        )}

        {isReturningFromOut && (
          <View style={styles.gapBox}>
            <Text style={styles.gapTitle}>Select reason for your break/outing:</Text>
            <View style={styles.gapRow}>
              {GAP_TYPES.map((g) => (
                <Pressable
                  key={g}
                  style={[styles.chip, selectedGap === g && styles.chipActive]}
                  onPress={() => setSelectedGap(g)}
                >
                  <Text style={selectedGap === g ? styles.chipTextActive : styles.chipText}>{g}</Text>
                </Pressable>
              ))}
            </View>
          </View>
        )}

        {errorMsg && <Text style={styles.error}>{errorMsg}</Text>}

        <Pressable
          style={[styles.punchBtn, nextPunchType === 'OUT' ? styles.outBtn : styles.inBtn]}
          onPress={() => punchMutation.mutate()}
          disabled={punchMutation.isPending}
        >
          <Text style={styles.punchText}>
            {punchMutation.isPending ? 'Recording...' : nextPunchType === 'IN' ? 'Check In' : 'Check Out'}
          </Text>
        </Pressable>
      </View>

      {todayQuery.data && todayQuery.data.punches.length > 0 && (
        <View style={styles.card}>
          <Text style={styles.cardTitle}>Today&apos;s Punches</Text>
          {todayQuery.data.punches.map((p) => (
            <Text key={p.id} style={styles.meta}>
              {p.punchType} — {new Date(p.serverTime).toLocaleTimeString()}
            </Text>
          ))}
        </View>
      )}
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  container: { flex: 1, padding: 16, backgroundColor: '#f5f7fb' },
  greeting: { fontSize: 20, fontWeight: '700', color: '#111827', marginBottom: 12 },
  card: { backgroundColor: '#fff', padding: 16, borderRadius: 10, marginBottom: 14, borderWidth: 1, borderColor: '#e5e7eb' },
  cardTitle: { fontSize: 16, fontWeight: '700', color: '#111827', marginBottom: 8 },
  status: { fontSize: 15, fontWeight: '600', color: '#1d4ed8', marginBottom: 4 },
  meta: { fontSize: 14, color: '#4b5563', marginTop: 2 },
  gapBox: { marginTop: 12 },
  gapTitle: { fontSize: 13, fontWeight: '600', color: '#374151', marginBottom: 6 },
  gapRow: { flexDirection: 'row', flexWrap: 'wrap', gap: 6 },
  chip: { paddingHorizontal: 10, paddingVertical: 6, borderRadius: 16, borderWidth: 1, borderColor: '#d1d5db' },
  chipActive: { backgroundColor: '#1d4ed8', borderColor: '#1d4ed8' },
  chipText: { fontSize: 12, color: '#374151' },
  chipTextActive: { fontSize: 12, color: '#fff', fontWeight: '600' },
  punchBtn: { marginTop: 16, paddingVertical: 14, borderRadius: 8, alignItems: 'center' },
  inBtn: { backgroundColor: '#16a34a' },
  outBtn: { backgroundColor: '#ea580c' },
  punchText: { color: '#fff', fontSize: 16, fontWeight: '700' },
  error: { color: '#dc2626', marginTop: 8 },
});

