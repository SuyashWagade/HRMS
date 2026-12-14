import React, { useEffect } from 'react';
import { ActivityIndicator, View } from 'react-native';
import { NavigationContainer } from '@react-navigation/native';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { useAuthStore } from './store/authStore';
import { refreshSession } from './api/client';
import { LoginScreen } from './screens/LoginScreen';
import { TabShellScreen } from './screens/TabShellScreen';

const queryClient = new QueryClient();

function RootNavigator() {
  const { user, hydrated, markHydrated } = useAuthStore();

  useEffect(() => {
    refreshSession().finally(() => markHydrated());
  }, [markHydrated]);

  if (!hydrated) {
    return (
      <View style={{ flex: 1, justifyContent: 'center', alignItems: 'center' }}>
        <ActivityIndicator size="large" />
      </View>
    );
  }

  return (
    <NavigationContainer>
      {user ? <TabShellScreen /> : <LoginScreen />}
    </NavigationContainer>
  );
}

export default function App() {
  return (
    <QueryClientProvider client={queryClient}>
      <RootNavigator />
    </QueryClientProvider>
  );
}

