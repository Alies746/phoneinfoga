package web

import (
	"testing"

	"github.com/stretchr/testify/require"
)

func TestValidSupportCode(t *testing.T) {
	require.True(t, validSupportCode("abc123"))
	require.True(t, validSupportCode("AbCdEf12"))
	require.False(t, validSupportCode(""))
	require.False(t, validSupportCode("abc 123"))
	require.False(t, validSupportCode("abc<script"))
}
