import React, { useState } from 'react';
import { ActivityIndicator, FlatList, Pressable, StyleSheet, Text, TextInput, View } from 'react-native';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { mobileApiFetch } from '../api/client';

interface LeaveType {
  id: string;
  code: string;
  name: string;
}

interface LeaveBalance {
  leaveTypeId: string;
  availableDays: number;
  usedDays: number;
  reservedDays: number;
}

interface LeaveRequest {
  id: string;
  startDate: string;
  endDate: string;
  totalDays: number;
  status: string;
  reason: string;
}

export function LeaveScreen() {
  const qc = useQueryClient();
  const [selectedType, setSelectedType] = useState<string>('');
  const [startDate, setStartDate] = useState(new Date().toISOString().slice(0, 10));
  const [endDate, setEndDate] = useState(new Date().toISOString().slice(0, 10));
  const [reason, setReason] = useState('');
  const [msg, setMsg] = useState<string | null>(null);

  const typesQuery = useQuery({
    queryKey: ['mobile-leave-types'],
    queryFn: () => mobileApiFetch<LeaveType[]>('/api/v1/leave/types'),
  });

  const balancesQuery = useQuery({
    queryKey: ['mobile-leave-balances'],
    queryFn: () => mobileApiFetch<LeaveBalance[]>('/api/v1/leave/my/balances'),
  });

  const requestsQuery = useQuery({
    queryKey: ['mobile-leave-requests'],
    queryFn: () => mobileApiFetch<LeaveRequest[]>('/api/v1/leave/my/requests'),
  });

  const applyMutation = useMutation({
    mutationFn: () =>
      mobileApiFetch('/api/v1/leave/requests', {
        method: 'POST',
        body: JSON.stringify({
          leaveTypeId: selectedType || typesQuery.data?.[0]?.id,
          startDate,
          endDate,
          reason,
        }),
      }),
    onSuccess: () => {
      setMsg('Leave request submitted');
      setReason('');
      qc.invalidateQueries({ queryKey: ['mobile-leave-balances'] });
      qc.invalidateQueries({ queryKey: ['mobile-leave-requests'] });
    },
    onError: (e: Error) => setMsg(e.message),
  });

  const cancelMutation = useMutation({
    mutationFn: (id: string) => mobileApiFetch(`/api/v1/leave/requests/${id}/cancel`, { method: 'POST' }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['mobile-leave-balances'] });
      qc.invalidateQueries({ queryKey: ['mobile-leave-requests'] });
    },
  });

  const typeMap = Object.fromEntries((typesQuery.data ?? []).map((t) => [t.id, t]));

  return (
    <View style={styles.container}>
      <Text style={styles.heading}>Leave Balances</Text>
      {balancesQuery.isLoading ? (
        <ActivityIndicator />
      ) : (
        <View style={styles.balanceRow}>
          {(balancesQuery.data ?? []).map((b) => (
            <View key={b.leaveTypeId} style={styles.balChip}>
              <Text style={styles.balCode}>{typeMap[b.leaveTypeId]?.code ?? 'LV'}</Text>
              <Text style={styles.balVal}>{b.availableDays}d</Text>
            </View>
          ))}
        </View>
      )}

      <View style={styles.card}>
        <Text style={styles.cardTitle}>Apply Leave</Text>
        <View style={styles.typeRow}>
          {(typesQuery.data ?? []).slice(0, 5).map((t) => {
            const active = (selectedType || typesQuery.data?.[0]?.id) === t.id;
            return (
              <Pressable
                key={t.id}
                style={[styles.chip, active && styles.chipActive]}
                onPress={() => setSelectedType(t.id)}
              >
                <Text style={active ? styles.chipTextActive : styles.chipText}>{t.code}</Text>
              </Pressable>
            );
          })}
        </View>
        <TextInput style={styles.input} value={startDate} onChangeText={setStartDate} placeholder="Start YYYY-MM-DD" />
        <TextInput style={styles.input} value={endDate} onChangeText={setEndDate} placeholder="End YYYY-MM-DD" />
        <TextInput style={styles.input} value={reason} onChangeText={setReason} placeholder="Reason" />
        {msg && <Text style={styles.msg}>{msg}</Text>}
        <Pressable
          style={styles.btn}
          onPress={() => applyMutation.mutate()}
          disabled={!reason || applyMutation.isPending}
        >
          <Text style={styles.btnText}>Submit Leave</Text>
        </Pressable>
      </View>

      <FlatList
        data={requestsQuery.data ?? []}
        keyExtractor={(item) => item.id}
        ListEmptyComponent={<Text style={styles.empty}>No leave requests yet.</Text>}
        renderItem={({ item }) => (
          <View style={styles.card}>
            <Text style={styles.reqTitle}>
              {item.startDate} to {item.endDate} ({item.totalDays}d) — {item.status}
            </Text>
            <Text style={styles.meta}>{item.reason}</Text>
            {(item.status === 'PENDING' || item.status === 'APPROVED') && (
              <Pressable style={styles.cancelBtn} onPress={() => cancelMutation.mutate(item.id)}>
                <Text style={styles.cancelText}>Cancel</Text>
              </Pressable>
            )}
          </View>
        )}
      />
    </View>
  );
}

const styles = StyleSheet.create({
  container: { flex: 1, padding: 16, backgroundColor: '#f5f7fb' },
  heading: { fontSize: 18, fontWeight: '700', color: '#111827', marginBottom: 8 },
  balanceRow: { flexDirection: 'row', flexWrap: 'wrap', gap: 8, marginBottom: 12 },
  balChip: { backgroundColor: '#fff', padding: 10, borderRadius: 8, borderWidth: 1, borderColor: '#e5e7eb', minWidth: 70, alignItems: 'center' },
  balCode: { fontSize: 12, fontWeight: '700', color: '#6b7280' },
  balVal: { fontSize: 16, fontWeight: '700', color: '#1d4ed8' },
  card: { backgroundColor: '#fff', padding: 12, borderRadius: 8, marginBottom: 10, borderWidth: 1, borderColor: '#e5e7eb' },
  cardTitle: { fontSize: 15, fontWeight: '700', marginBottom: 8, color: '#111827' },
  typeRow: { flexDirection: 'row', flexWrap: 'wrap', gap: 6, marginBottom: 8 },
  chip: { paddingHorizontal: 10, paddingVertical: 5, borderRadius: 14, borderWidth: 1, borderColor: '#d1d5db' },
  chipActive: { backgroundColor: '#1d4ed8', borderColor: '#1d4ed8' },
  chipText: { fontSize: 12, color: '#374151' },
  chipTextActive: { fontSize: 12, color: '#fff', fontWeight: '600' },
  input: { borderWidth: 1, borderColor: '#d1d5db', borderRadius: 6, padding: 8, marginBottom: 8 },
  btn: { backgroundColor: '#1d4ed8', paddingVertical: 10, borderRadius: 6, alignItems: 'center' },
  btnText: { color: '#fff', fontWeight: '600' },
  reqTitle: { fontSize: 14, fontWeight: '600', color: '#111827' },
  meta: { fontSize: 13, color: '#4b5563', marginTop: 2 },
  cancelBtn: { marginTop: 6, alignSelf: 'flex-start', paddingHorizontal: 10, paddingVertical: 4, borderRadius: 4, backgroundColor: '#fee2e2' },
  cancelText: { color: '#dc2626', fontSize: 12, fontWeight: '600' },
  msg: { color: '#1d4ed8', marginBottom: 8, fontSize: 13 },
  empty: { color: '#6b7280', textAlign: 'center', marginTop: 16 },
});

